package dev.seekos.desktop;

import dev.seekos.search.SearchQuery;
import dev.seekos.storage.WorkspaceIndex;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static dev.seekos.desktop.SearchView.*;
import static org.junit.jupiter.api.Assertions.*;

class PerformanceTest {
    @TempDir Path temp;

    @Test void dashboardTracksOnlyCompletedWorkAndActionsAreIndependent() throws Exception {
        var current = new AtomicReference<Monitor.Status>();
        try (var monitor = new Monitor(temp.resolve("index.sqlite"), current::set)) {
            monitor.start(true);
            var metrics = new Performance(monitor);
            var empty = metrics.snapshot(current.get());
            assertNull(empty.library().batch());
            assertEquals(0, empty.latency().count());
            var root = Files.createDirectory(temp.resolve("Root")).toRealPath();
            Files.writeString(root.resolve("one.txt"), "needle");
            monitor.add(List.of(root));
            for (long nanos : new long[]{17, 83, 44}) metrics.record(nanos);
            monitor.index.search("needle");
            monitor.index.search("NEEDLE");
            var measured = metrics.snapshot(current.get());
            assertEquals(1, measured.folders());
            assertEquals(1, measured.library().files());
            assertEquals("Monitoring paused", measured.watcher());
            assertEquals(1, measured.library().batch().counts().added());
            assertEquals(44, measured.latency().p50());
            assertEquals(83, measured.latency().p95());
            assertEquals(.5, measured.cache().hitRate());
            metrics.reset();
            var reset = metrics.snapshot(current.get());
            assertEquals(0, reset.latency().count());
            assertEquals(0, reset.cache().hits());
            assertEquals(1, reset.cache().entries());
            assertNull(reset.library().batch());
            monitor.index.search("needle");
            metrics.clear();
            assertEquals(1, monitor.index.cache().stats().hits());
            assertEquals(0, monitor.index.cache().stats().entries());
            assertEquals(1, monitor.index.fileCount());
            monitor.remove(root);
            assertEquals(0, metrics.snapshot(current.get()).library().files());
        }
    }

    @Test @Timeout(65) void realWatcherRefreshesNegativeAndPositiveEntries() throws Exception {
        var published = new LinkedBlockingQueue<Monitor.Status>();
        try (var monitor = new Monitor(temp.resolve("live.sqlite"), status -> {
            if (status.committed() && status.label().startsWith("Watching")) published.add(status);
        })) {
            var root = Files.createDirectory(temp.resolve("Live")).toRealPath();
            monitor.start(false);
            monitor.add(List.of(root));
            assertNotNull(published.poll(15, TimeUnit.SECONDS));
            assertTrue(monitor.index.search("item").isEmpty());
            assertTrue(monitor.index.search("item").isEmpty());
            assertEquals(1, monitor.index.cache().stats().hits());
            var file = Files.writeString(root.resolve("Note.txt"), "item");
            assertNotNull(published.poll(15, TimeUnit.SECONDS));
            assertEquals(1, monitor.index.search("item").size());
            assertEquals(1, monitor.index.search("item").size());
            Files.writeString(file, "updated");
            assertNotNull(published.poll(15, TimeUnit.SECONDS));
            assertTrue(monitor.index.search("item").isEmpty());
            monitor.pause(true);
            Files.delete(file);
            assertEquals(1, monitor.index.search("updated").size());
            monitor.pause(false);
            assertNotNull(published.poll(15, TimeUnit.SECONDS));
            assertTrue(monitor.index.search("updated").isEmpty());
        }
    }

    @Test void desktopDemoParityAndFilterIsolation() throws Exception {
        var db = temp.resolve("demo.sqlite");
        var roots = Demo.install(temp.toRealPath());
        var index = new WorkspaceIndex(db);
        index.register(roots);
        for (var root : roots) new dev.seekos.storage.SqliteIndexStore(db).refresh(root);
        assertEquals(9, index.fileCount());
        var input = SearchQuery.parse("binary search");
        var hits = index.search(input, true);
        var view = filter(hits, Scope.SEARCH, null, 0, Sort.RELEVANCE, Set.of(), List.of(), input);
        assertArrayEquals(new int[]{6,3,1,2}, view.counts());
        assertEquals("BinarySearch.java", view.hits().getFirst().name());
        assertEquals(3, view.hits().getFirst().result().line());
        var pdf = filter(index.search(input, true), Scope.SEARCH, roots.get(1), 2, Sort.RELEVANCE, Set.of(), List.of(), input);
        assertArrayEquals(new int[]{3,0,1,2}, pdf.counts());
        assertEquals("Algorithms.pdf", pdf.hits().getFirst().name());
        assertEquals(2, pdf.hits().getFirst().result().page());
        assertEquals(3, index.search("getOrDefault").size());
        assertEquals(2, index.search("calls:getOrDefault").size());
        assertEquals(1, index.search("method:getOrDefault").size());
        assertEquals(2, index.search("uses:HashMap calls:getOrDefault").size());
        assertTrue(index.search("calls:getordefault").isEmpty());
        assertEquals(3, index.search("deadlock type:pdf").getFirst().result().page());
        assertTrue(index.search("deadlock binary type:pdf").isEmpty());
        assertEquals(1, index.search("type:pdf").size());
        assertEquals(9, index.search("").size());
        assertEquals(view.hits(), filter(new WorkspaceIndex(db).search("binary search"), Scope.SEARCH, null,
                0, Sort.RELEVANCE, Set.of(), List.of(), input).hits());
    }

    @Test void scopesAndExplicitOrdersOverrideAutomaticRelevance() throws Exception {
        var root = Files.createDirectory(temp.resolve("Samples")).toRealPath();
        Files.writeString(root.resolve("BinarySearch.md"), "binary search");
        Files.writeString(root.resolve("A.txt"), "binary search");
        Files.writeString(root.resolve("BinarySearch.txt"), "unrelated");
        var db = temp.resolve("test.sqlite");
        new dev.seekos.storage.SqliteIndexStore(db).refresh(root);
        var index = new WorkspaceIndex(db);
        var q = SearchQuery.parse("binary search");
        var data = index.search(q, true);
        assertEquals(2, data.size());
        var a = data.getFirst();
        var b = data.getLast();
        assertEquals("A.txt", a.name());
        for (var sort : Sort.values()) {
            var expected = sort == Sort.DEFAULT || sort == Sort.NAME ? a : b;
            assertEquals(expected, filter(data, Scope.SEARCH, null, 0, sort, Set.of(), List.of(), q).hits().getFirst());
        }
        assertEquals(List.of(a), filter(data, Scope.STARRED, null, 0, Sort.RELEVANCE,
                Set.of(a.path()), List.of(), q).hits());
        assertEquals(List.of(a, b), filter(data, Scope.RECENT, null, 0, Sort.RELEVANCE,
                Set.of(), List.of(a.path(), b.path()), q).hits());
        assertEquals(Sort.DEFAULT, Sort.RELEVANCE.effective(Scope.SEARCH, SearchQuery.parse("type:txt")));
        assertEquals(Sort.DEFAULT, Sort.RELEVANCE.effective(Scope.SEARCH, SearchQuery.parse("")));
    }

    @Test void identicalNamesInDifferentRootsKeepTheirOrderAcrossReopen() throws Exception {
        var roots = List.of(Files.createDirectory(temp.resolve("Z")).toRealPath(),
                Files.createDirectory(temp.resolve("A")).toRealPath());
        var db = temp.resolve("ties.sqlite");
        var writer = new dev.seekos.storage.SqliteIndexStore(db);
        for (Path root : roots) {
            Files.writeString(root.resolve("Café notes.md"), "café notes");
            writer.refresh(root);
        }
        var query = SearchQuery.parse("café notes");
        for (int attempt = 0; attempt < 2; attempt++) {
            var matches = new WorkspaceIndex(db).search(query, true);
            var view = filter(matches.reversed(), Scope.SEARCH, null, 0, Sort.RELEVANCE, Set.of(), List.of(), query);
            assertEquals(roots, view.hits().stream().map(WorkspaceIndex.Hit::root).toList());
            assertArrayEquals(new int[]{2,0,0,2}, view.counts());
        }
    }
}
