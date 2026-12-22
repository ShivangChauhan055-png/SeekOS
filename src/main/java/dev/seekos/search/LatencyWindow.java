package dev.seekos.search;

import java.util.Arrays;

/** Nearest-rank percentiles over the last N completed requests. All samples are nanoseconds. */
public final class LatencyWindow {
    public record Snapshot(int count, long latest, long p50, long p95) {}
    private final long[] samples;
    private int count, next;

    public LatencyWindow(int capacity) {
        if (capacity < 1) throw new IllegalArgumentException("Positive window size required.");
        samples = new long[capacity];
    }

    public synchronized void record(long nanos) {
        if (nanos < 0) throw new IllegalArgumentException("Negative latency.");
        samples[next] = nanos;
        next = (next + 1) % samples.length;
        count = Math.min(samples.length, count + 1);
    }

    public synchronized Snapshot snapshot() {
        if (count == 0) return new Snapshot(0, 0, 0, 0);
        long latest = samples[(next + samples.length - 1) % samples.length];
        long[] ordered = Arrays.copyOf(samples, count);
        Arrays.sort(ordered);
        return new Snapshot(count, latest, ordered[(int) Math.ceil(count * .5) - 1],
                ordered[(int) Math.ceil(count * .95) - 1]);
    }

    public synchronized void reset() { count = next = 0; }
}
