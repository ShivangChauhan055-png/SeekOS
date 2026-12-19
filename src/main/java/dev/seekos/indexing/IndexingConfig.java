package dev.seekos.indexing;

/** Bounds are also enforced for callers outside the CLI. */
public record IndexingConfig(int threads, int queueSize, int debounceMillis, int reconcileSeconds) {
    public IndexingConfig {
        range("threads", threads, 1, 16);
        range("queue-size", queueSize, 1, 4096);
        range("debounce-ms", debounceMillis, 1, 60000);
        range("reconcile-seconds", reconcileSeconds, 1, 86400);
    }

    private static void range(String name, int value, int min, int max) {
        if (value < min || value > max) {
            throw new IllegalArgumentException("--" + name + " must be between " + min + " and " + max);
        }
    }

    public static IndexingConfig defaults() {
        int processors = Runtime.getRuntime().availableProcessors();
        return new IndexingConfig(Math.min(4, Math.max(1, processors - 1)), 64, 400, 60);
    }
}
