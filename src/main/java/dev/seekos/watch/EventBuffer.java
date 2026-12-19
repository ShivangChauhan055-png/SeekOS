package dev.seekos.watch;

import dev.seekos.indexing.IndexingConfig;
import dev.seekos.indexing.IndexingStats;
import dev.seekos.indexing.IndexingTask.Operation;
import dev.seekos.storage.DatabaseWriter.Batch;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** One monitor protects the per-root generations, coalesced paths and timer deadlines. */
final class EventBuffer {
    private static final class Pending {
        final Map<Path, Operation> changes = new HashMap<>();
        long generation;
        boolean full = true;
        long due = System.nanoTime();
        long periodic = Long.MAX_VALUE;
    }

    private final Map<Path, Pending> roots = new LinkedHashMap<>();
    private final IndexingStats stats;
    private final int capacity;
    private final long quiet, period;

    EventBuffer(List<Path> paths, IndexingConfig config, IndexingStats stats) {
        this.stats = stats;
        capacity = config.queueSize();
        quiet = TimeUnit.MILLISECONDS.toNanos(config.debounceMillis());
        period = TimeUnit.SECONDS.toNanos(config.reconcileSeconds());
        paths.forEach(root -> roots.put(root, new Pending()));
    }

    synchronized void change(Path root, Path path, Operation operation) {
        Pending p = roots.get(root);
        p.generation++;
        if (p.full || p.changes.put(path, operation) != null) stats.coalesced(1);
        if (p.changes.size() > capacity) {
            p.changes.clear();
            p.full = true;
            stats.saturated();
        }
        p.due = System.nanoTime() + quiet;
        notifyAll();
    }

    synchronized void rescan(Path root) {
        Pending p = roots.get(root);
        p.generation++;
        schedule(p, quiet);
    }

    private void schedule(Pending p, long delay) {
        p.changes.clear();
        p.full = true;
        p.due = System.nanoTime() + delay;
        p.periodic = Long.MAX_VALUE;
        notifyAll();
    }

    synchronized void retry(Path root, long delayMillis) {
        schedule(roots.get(root), TimeUnit.MILLISECONDS.toNanos(delayMillis));
    }

    synchronized void finished(Batch batch) {
        Pending p = roots.get(batch.root());
        if (batch.full()) p.periodic = System.nanoTime() + period;
    }

    synchronized Batch take() throws InterruptedException {
        while (true) {
            long now = System.nanoTime();
            long earliest = Long.MAX_VALUE;
            Path selected = null;
            for (var entry : roots.entrySet()) {
                var p = entry.getValue();
                long deadline = Math.min(p.due, p.periodic);
                if (deadline < earliest) {
                    earliest = deadline;
                    selected = entry.getKey();
                }
            }
            if (selected == null) {
                wait();
            } else if (earliest > now) {
                TimeUnit.NANOSECONDS.timedWait(this, earliest - now);
            } else {
                Pending p = roots.get(selected);
                long generation = p.generation;
                boolean full = p.full || p.periodic <= now;
                var batch = new Batch(selected, generation, full ? Map.of() : p.changes,
                        () -> current(p, generation));
                p.full = false;
                p.changes.clear();
                p.due = Long.MAX_VALUE;
                if (full) p.periodic = Long.MAX_VALUE;
                return batch;
            }
        }
    }

    private synchronized boolean current(Pending p, long expected) {
        return p.generation == expected;
    }
}
