package dev.seekos.storage;

import dev.seekos.indexing.*;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/** A single owner for each JDBC writing session. Both CLI modes use this entry point. */
public final class DatabaseWriter implements AutoCloseable {
    public record Batch(Path root, long generation, Map<Path, IndexingTask.Operation> changes,
                        BooleanSupplier current) {
        public Batch {
            changes = Map.copyOf(changes);
        }

        public boolean full() { return changes.isEmpty(); }

        void validate() throws IOException {
            if (Thread.currentThread().isInterrupted() || !current.getAsBoolean()) {
                throw new IOException("Indexing generation superseded or cancelled.");
            }
        }
    }

    private final Path database;
    private final IndexingStats stats;
    private final FilePipeline pipeline;
    private final ExecutorService writer = new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS,
            new ArrayBlockingQueue<>(1), Thread.ofPlatform().daemon().name("seekos-writer").factory());

    public DatabaseWriter(Path database, IndexingConfig config, IndexingStats stats) {
        this.database = database.toAbsolutePath().normalize();
        this.stats = stats;
        this.pipeline = new FilePipeline(config, stats);
    }

    public IndexStore.Refresh refresh(Path directory) throws IOException {
        return submit(new Batch(directory, 0, Map.of(), () -> true));
    }

    public IndexStore.Refresh submit(Batch batch) throws IOException { return submit(batch, false); }

    public synchronized IndexStore.Refresh submit(Batch batch, boolean singleFile) throws IOException {
        if (writer.isShutdown()) throw new IOException("Writer stopped.");
        Future<IndexStore.Refresh> result;
        try {
            result = writer.submit(() -> new FolderRefresh(database, pipeline, stats).run(batch, singleFile));
            try {
                return result.get();
            } catch (InterruptedException e) {
                result.cancel(true);
                Thread.currentThread().interrupt();
                throw new IOException("Indexing interrupted.", e);
            }
        } catch (ExecutionException e) {
            if (e.getCause() instanceof IOException error) throw error;
            throw new IOException("Indexing failed before completion.", e.getCause());
        } catch (RejectedExecutionException | CancellationException e) {
            throw new IOException("Writer stopped.", e);
        }
    }

    @Override public void close() {
        for (Runnable pending : writer.shutdownNow()) {
            if (pending instanceof Future<?> task) task.cancel(true);
        }
        pipeline.close();
        try {
            writer.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
