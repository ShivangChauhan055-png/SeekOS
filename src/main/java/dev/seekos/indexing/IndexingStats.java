package dev.seekos.indexing;

import java.time.Instant;
import dev.seekos.extract.DocumentData;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** Cumulative counters count attempts, including work superseded by a newer batch. */
public final class IndexingStats {
    private final Map<String, AtomicLong> diagnosticCounts = new ConcurrentHashMap<>();

    public void observe(DocumentData data) {
        if (data.state() != DocumentData.State.OK) {
            diagnosticCounts.computeIfAbsent(data.state().name(), key -> new AtomicLong()).incrementAndGet();
        }
    }

    public Map<String, Long> diagnostics() {
        Map<String, Long> values = new TreeMap<>();
        diagnosticCounts.forEach((key, count) -> values.put(key, count.get()));
        return values;
    }

    private final AtomicInteger active = new AtomicInteger();
    private final AtomicInteger peak = new AtomicInteger();
    private final AtomicLong completed = new AtomicLong();
    private final AtomicLong failed = new AtomicLong();
    private final AtomicLong events = new AtomicLong();
    private final AtomicLong ignored = new AtomicLong();
    private final AtomicLong combined = new AtomicLong();
    private final AtomicLong pressure = new AtomicLong();
    private final AtomicLong stale = new AtomicLong();
    private volatile int pending, writes;
    private volatile long files, durationMillis;
    private volatile double rate;
    private volatile Instant lastCommit;

    public record Snapshot(long indexedFiles, int active, int peakWorkers, int queued, int writeQueue,
                           long completed, long failed, long events, long ignored, long coalesced,
                           long backpressure, long superseded, long durationMillis,
                           double filesPerSecond, Instant lastCommit) {}

    public Snapshot snapshot() {
        return new Snapshot(files, active.get(), peak.get(), pending, writes, completed.get(), failed.get(),
                events.get(), ignored.get(), combined.get(), pressure.get(), stale.get(),
                durationMillis, rate, lastCommit);
    }

    public void started() { peak.accumulateAndGet(active.incrementAndGet(), Math::max); }
    public void finished(boolean success) {
        active.decrementAndGet();
        if (success) completed.incrementAndGet();
        else failed.incrementAndGet();
    }
    public void queues(int jobs, int results) { pending = jobs; writes = results; }
    public void saturated() { pressure.incrementAndGet(); }
    public void event(int count) { events.addAndGet(count); }
    public void ignored(int count) { ignored.addAndGet(count); }
    public void coalesced(int count) { combined.addAndGet(count); }
    public void superseded() { stale.incrementAndGet(); }
    public void committed(long total, long tasks, long nanos) {
        files = total;
        durationMillis = nanos / 1_000_000;
        rate = tasks * 1_000_000_000.0 / Math.max(1, nanos);
        lastCommit = Instant.now();
    }
}
