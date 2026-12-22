package dev.seekos.desktop;

import dev.seekos.search.LatencyWindow;
import dev.seekos.storage.IndexStore;
import dev.seekos.storage.ResultCache;

/** A numeric view of this session. No queries, file names or hit lists enter the timing window. */
final class Performance {
    record Batch(IndexStore.Refresh counts, long millis) {}
    record Library(long files, Batch batch) {}
    record Snapshot(Library library, int folders, String watcher, LatencyWindow.Snapshot latency,
                    ResultCache.Stats cache) {}

    private final LatencyWindow latency = new LatencyWindow(128);
    private final Monitor monitor;
    private final ResultCache cache;

    Performance(Monitor monitor) {
        this.monitor = monitor;
        cache = monitor.index.cache();
    }

    void record(long nanos) { latency.record(nanos); }
    void clear() { cache.clear(); }
    void allowHistory(boolean enabled) { cache.setEnabled(enabled); }

    void reset() {
        latency.reset();
        cache.resetCounters();
        monitor.resetBatch();
    }

    Snapshot snapshot(Monitor.Status status) {
        return new Snapshot(monitor.library(), status.folders().size(), status.label(), latency.snapshot(), cache.stats());
    }
}
