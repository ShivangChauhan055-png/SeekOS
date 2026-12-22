package dev.seekos.storage;

import dev.seekos.search.SearchQuery;
import dev.seekos.storage.WorkspaceIndex.Hit;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

/** One workspace, one access-order map. Database reads never run under either monitor. */
public final class ResultCache {
    public record Stats(long hits, long misses, long evictions, long oversized,
                        int entries, int capacity, int retained, int budget) {
        public double hitRate() { return hits + misses == 0 ? 0 : (double) hits / (hits + misses); }
    }

    @FunctionalInterface
    interface Loader { List<Hit> read() throws IOException; }

    private record Key(long generation, List<String> words, String type, List<SearchQuery.Filter> filters) {}

    // Writers may be restarted or used by a separate adapter in the same JVM.
    // Weak keys keep a closed workspace from being retained by the notification registry.
    private static final Map<ResultCache, Path> SUBSCRIBERS = new WeakHashMap<>();
    private final LinkedHashMap<Key, List<Hit>> entries = new LinkedHashMap<>(16, .75f, true);
    private final int capacity, budget;
    private int retained;
    private long generation, hits, misses, evictions, oversized;
    private volatile boolean subscribed;
    private boolean enabled = true;
    private volatile long indexRevision;

    ResultCache(int capacity, int budget) {
        if (capacity < 1 || budget < 1) throw new IllegalArgumentException("Positive cache limits required.");
        this.capacity = capacity;
        this.budget = budget;
    }

    void subscribe(Path workspace) throws IOException {
        if (subscribed) return;
        Path canonical = workspace.toRealPath();
        synchronized (SUBSCRIBERS) {
            SUBSCRIBERS.put(this, canonical);
            subscribed = true;
        }
    }

    /** Called only after a successful transaction that modified the durable index. */
    static void committed(Path canonical) {
        synchronized (SUBSCRIBERS) {
            SUBSCRIBERS.forEach((cache, path) -> {
                if (path.equals(canonical)) cache.invalidateIndex();
            });
        }
    }

    private synchronized void invalidateIndex() {
        clear();
        indexRevision++;
    }

    public long indexRevision() { return indexRevision; }

    public synchronized void setEnabled(boolean enabled) {
        this.enabled = enabled;
        if (!enabled) clear();
    }

    List<Hit> get(SearchQuery query, Loader loader) throws IOException {
        Key key;
        synchronized (this) {
            if (!enabled) key = null;
            else {
                key = new Key(generation, List.copyOf(query.words()), query.type(), List.copyOf(query.filters()));
                var cached = entries.get(key);
                if (cached != null) {
                    hits++;
                    return cached;
                }
                misses++;
            }
        }

        List<Hit> result = List.copyOf(loader.read());
        if (key == null) return result;
        synchronized (this) {
            // A commit, Clear cache or a privacy change may have won while we were reading.
            if (generation != key.generation() || Thread.currentThread().isInterrupted()) return result;
            if (result.size() > budget) {
                oversized++;
                return result;
            }
            if (entries.putIfAbsent(key, result) == null) retained += result.size();
            while (entries.size() > capacity || retained > budget) {
                retained -= entries.pollFirstEntry().getValue().size();
                evictions++;
            }
        }
        return result;
    }

    public synchronized void clear() {
        generation++;
        entries.clear();
        retained = 0;
    }

    public synchronized void resetCounters() { hits = misses = evictions = oversized = 0; }

    public synchronized Stats stats() {
        return new Stats(hits, misses, evictions, oversized, entries.size(), capacity, retained, budget);
    }
}
