package dev.seekos.storage;

import dev.seekos.search.SearchQuery;
import dev.seekos.search.SearchResult;
import dev.seekos.storage.WorkspaceIndex.Hit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class ResultCacheTest {
    @TempDir Path temp;
    private final ResultCache cache = new ResultCache(2, 3);

    private Hit hit() {
        var file = Path.of("Note.txt");
        return new Hit(temp, file, new SearchResult(file, "txt", 3, null, List.of(), ""));
    }

    @Test void promotesAnEmptyAnswerAndEvictsLeastRecentlyUsed() throws Exception {
        var a = SearchQuery.parse("a");
        var b = SearchQuery.parse("b");
        cache.get(a, List::of);
        cache.get(b, () -> List.of(hit()));
        assertTrue(cache.get(a, () -> fail("cached negative")).isEmpty());
        cache.get(SearchQuery.parse("c"), List::of);
        assertEquals(1, cache.stats().evictions());
        assertEquals(0, cache.stats().retained());
        cache.get(b, List::of);
        assertEquals(4, cache.stats().misses());
        assertEquals(2, cache.stats().entries());
    }

    @Test void retainedHitLimitIsIndependentOfEntryCapacity() throws Exception {
        var two = List.of(hit(), hit());
        cache.get(SearchQuery.parse("a"), () -> two);
        cache.get(SearchQuery.parse("b"), () -> two);
        assertEquals(1, cache.stats().evictions());
        assertEquals(2, cache.stats().retained());
        var big = Collections.nCopies(4, hit());
        assertEquals(big, cache.get(SearchQuery.parse("big"), () -> big));
        assertEquals(1, cache.stats().oversized());
        assertEquals(1, cache.stats().entries());
        assertEquals(2, cache.stats().retained());
    }

    @Test void keysKeepExactIdentifiersTypesAndArgumentOrder() throws Exception {
        var shared = new ResultCache(12, 20);
        var inputs = List.of("foo bar", "bar foo", "foo bar type:pdf", "foo bar type:java", "calls:Add",
                "calls:add", "method:add", "class:A calls:add", "calls:add class:A");
        for (var q : inputs) shared.get(SearchQuery.parse(q), List::of);
        shared.get(SearchQuery.parse("  FoO bar FOO "), () -> fail("equivalent"));
        assertEquals(inputs.size(), shared.stats().misses());
        assertEquals(1, shared.stats().hits());
    }

    @Test void snapshotsCannotBeMutatedOrPoisonedByFailure() throws Exception {
        var q = SearchQuery.parse("a");
        assertThrows(IOException.class, () -> cache.get(q, () -> { throw new IOException(); }));
        var input = new ArrayList<>(List.of(hit()));
        var snapshot = cache.get(q, () -> input);
        input.clear();
        assertThrows(UnsupportedOperationException.class, snapshot::clear);
        assertEquals(1, cache.get(q, List::of).size());
    }

    @Test void delayedReadCannotRefillAnInvalidatedGeneration() throws Exception {
        var db = Files.createFile(temp.resolve("test.sqlite")).toRealPath();
        cache.subscribe(db);
        var q = SearchQuery.parse("term");
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var old = pool.submit(() -> cache.get(q, () -> {
                entered.countDown();
                try { assertTrue(release.await(10, TimeUnit.SECONDS)); }
                catch (InterruptedException e) { throw new IOException(e); }
                return List.of(hit());
            }));
            try {
                assertTrue(entered.await(5, TimeUnit.SECONDS));
                pool.submit(() -> ResultCache.committed(db)).get(5, TimeUnit.SECONDS);
                cache.get(q, List::of);
            } finally { release.countDown(); }
            old.get(5, TimeUnit.SECONDS);
            assertTrue(cache.get(q, () -> fail("new entry was replaced")).isEmpty());
            assertEquals(0, cache.stats().retained());
            assertEquals(1, cache.indexRevision());
        }
    }

    @Test void simultaneousMissesReadOutsideTheLockAndOnlyAccountOnce() throws Exception {
        var barrier = new CyclicBarrier(4);
        var q = SearchQuery.parse("abc");
        try (var pool = Executors.newFixedThreadPool(4)) {
            var jobs = new ArrayList<Future<List<Hit>>>();
            for (int i = 0; i < 4; i++) jobs.add(pool.submit(() -> cache.get(q, () -> {
                try { barrier.await(5, TimeUnit.SECONDS); }
                catch (Exception e) { throw new IOException(e); }
                return List.of(hit());
            })));
            for (var result : jobs) assertEquals(List.of(hit()), result.get(8, TimeUnit.SECONDS));
        }
        assertEquals(4, cache.stats().misses());
        assertEquals(1, cache.stats().retained());
        assertEquals(1, cache.stats().entries());
    }
}
