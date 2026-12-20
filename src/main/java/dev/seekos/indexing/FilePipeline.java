package dev.seekos.indexing;

import dev.seekos.search.FolderScanner;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.*;
import java.util.function.Function;

import static dev.seekos.indexing.IndexingTask.*;

/** One producer also drains results. It never blocks on a full input queue. */
public final class FilePipeline implements AutoCloseable {
    private final IndexingConfig config;
    private final IndexingStats stats;
    private final ThreadPoolExecutor workers;
    private final Function<IndexingTask, Result> processor;

    public FilePipeline(IndexingConfig config, IndexingStats stats) {
        this(config, stats, defaultProcessor());
    }

    private static Function<IndexingTask, Result> defaultProcessor() {
        var scanner = new FolderScanner();
        return task -> {
            try {
                return task.process(scanner);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new CancellationException();
            }
        };
    }

    FilePipeline(IndexingConfig config, IndexingStats stats, Function<IndexingTask, Result> processor) {
        this.config = config;
        this.stats = stats;
        this.processor = processor;
        workers = new ThreadPoolExecutor(config.threads(), config.threads(), 0, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(config.threads()),
                Thread.ofPlatform().daemon().name("seekos-worker-", 1).factory());
    }

    @FunctionalInterface
    public interface Sink<E extends Exception> {
        void accept(Result result) throws E;
    }

    /** Per-pass queues isolate cancelled generations. Only the writer calls this method. */
    public <E extends Exception> void run(Iterator<IndexingTask> tasks, Sink<E> sink)
            throws E, InterruptedException {
        if (!tasks.hasNext()) return;
        var jobs = new ArrayBlockingQueue<IndexingTask>(config.queueSize());
        // Parsed maps are much heavier than paths. Cap this queue separately.
        var results = new ArrayBlockingQueue<Result>(Math.min(config.queueSize(), config.threads()));
        List<Future<?>> loops = new ArrayList<>();
        try {
            for (int i = 0; i < config.threads(); i++) {
                loops.add(workers.submit(() -> consume(jobs, results)));
            }
            IndexingTask next = tasks.next();
            int outstanding = 0;
            while (next != null || outstanding > 0) {
                if (Thread.interrupted()) throw new InterruptedException();
                if (next != null && jobs.offer(next)) {
                    outstanding++;
                    next = tasks.hasNext() ? tasks.next() : null;
                } else {
                    if (next != null) stats.saturated();
                    Result ready = results.poll(1, TimeUnit.SECONDS);
                    if (ready == null) {
                        if (loops.stream().anyMatch(Future::isDone)) {
                            throw new IllegalStateException("Indexing worker stopped unexpectedly.");
                        }
                        continue;
                    }
                    sink.accept(ready);
                    outstanding--;
                }
                stats.queues(jobs.size(), results.size());
            }
        } finally {
            loops.forEach(loop -> loop.cancel(true));
            workers.purge();
            stats.queues(0, 0);
        }
    }

    private void consume(BlockingQueue<IndexingTask> jobs, BlockingQueue<Result> results) {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                var task = jobs.take();
                stats.started();
                Result result = null;
                try {
                    result = processor.apply(task);
                    stats.observe(result.data());
                } catch (RuntimeException failure) {
                    if (Thread.currentThread().isInterrupted()) return;
                    result = task.empty(Status.SKIPPED);
                } finally {
                    stats.finished(result != null && result.status() != Status.SKIPPED
                            && result.status() != Status.REJECTED);
                }
                results.put(result);
            }
        } catch (InterruptedException cancelled) {
            Thread.currentThread().interrupt();
        }
    }

    @Override public void close() {
        workers.shutdownNow();
        try {
            workers.awaitTermination(1, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
