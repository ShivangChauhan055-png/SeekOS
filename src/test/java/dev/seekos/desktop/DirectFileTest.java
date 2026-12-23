package dev.seekos.desktop;

import dev.seekos.storage.WorkspaceIndex;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(75)
class DirectFileTest {
    @TempDir Path home;
    private Path downloads, db;
    private Monitor monitor;
    private final AtomicReference<Monitor.Status> status = new AtomicReference<>();

    @BeforeEach void setup() throws Exception {
        downloads = Files.createDirectory(home.resolve("Downloads 例")).toRealPath();
        db = home.resolve("local.sqlite");
        monitor = new Monitor(db, status::set);
    }

    @AfterEach void close() { monitor.close(); }

    @Test void pdfPreviewScopePersistenceAndRemoval() throws Exception {
        var notes = downloads.resolve("Operating Systems.PDF");
        try (var input = Demo.class.getResourceAsStream("/desktop/demo/Study notes/DSA/Algorithms.pdf")) {
            Files.copy(Objects.requireNonNull(input), notes);
        }
        Files.copy(notes, downloads.resolve("Other.pdf"));
        Files.writeString(downloads.resolve("Private.md"), "secret");
        monitor.start(true);
        monitor.addFiles(List.of(notes));
        var index = monitor.index;
        assertEquals(1, index.fileCount());
        var hit = index.search("deadlock type:pdf").getFirst();
        assertEquals(3, hit.result().page());
        assertEquals(notes, hit.path());
        assertEquals(notes, hit.root());
        assertTrue(index.missing(Set.of(notes)).isEmpty());
        var access = new FileAccess();
        access.authorize(status.get().sources());
        assertFalse(new PreviewLoader(access).page(hit, 3, 400, Set.of("deadlock")).marks().isEmpty());
        var folder = Files.createDirectory(downloads.resolveSibling("Notes"));
        Files.writeString(folder.resolve("Terms.txt"), "deadlock");
        monitor.add(List.of(folder));
        monitor.refresh(null);
        assertEquals(2, index.search("deadlock").size());
        assertEquals(List.of(notes), SearchView.filter(index.search("deadlock"), SearchView.Scope.SEARCH,
                notes, 0, SearchView.Sort.DEFAULT, Set.of(), List.of()).hits().stream()
                .map(WorkspaceIndex.Hit::path).toList());
        monitor.close();
        monitor = new Monitor(db, status::set);
        monitor.start(true);
        assertEquals(Set.of(notes), status.get().singleFiles());
        assertEquals(List.of(folder), status.get().folders());
        assertEquals(notes, monitor.index.search("deadlock type:pdf").getFirst().path());
        monitor.remove(notes);
        assertTrue(monitor.index.singleFiles().isEmpty());
        assertTrue(monitor.index.search("deadlock type:pdf").isEmpty());
        assertEquals(1, monitor.index.search("deadlock").size());
        assertTrue(Files.isRegularFile(notes));
        access.authorize(status.get().sources());
        assertThrows(IOException.class, () -> access.resolve(hit));
    }

    @Test void siblingsShareWatcherButOnlySelectedFilesAreSearched() throws Exception {
        var a = Files.writeString(downloads.resolve("one.txt"), "alpha");
        var b = Files.writeString(downloads.resolve("two.md"), "beta");
        monitor.start(false);
        monitor.addFiles(List.of(a, b, a));
        expect("alpha", 1);
        expect("beta", 1);
        Files.writeString(downloads.resolve("private.txt"), "privateword");
        Files.writeString(a, "updated");
        Files.writeString(b, "updated");
        expect("updated", 2);
        expect("alpha", 0);
        Files.delete(a);
        expect("updated", 1);
        Files.writeString(a, "recreated");
        expect("recreated", 1);
        assertTrue(monitor.index.search("privateword").isEmpty());
        assertEquals(2, monitor.index.fileCount());
        monitor.remove(a);
        Files.writeString(a, "ignored");
        Files.writeString(b, "remaining");
        expect("remaining", 1);
        assertEquals(1, monitor.index.fileCount());
        assertTrue(monitor.index.search("ignored").isEmpty());
    }

    @Test void replacedFileNeverBecomesAFolder() throws Exception {
        Path f = Files.writeString(downloads.resolve("Note.txt"), "old");
        monitor.start(true);
        monitor.addFiles(List.of(f));
        Files.delete(f);
        Files.writeString(Files.createDirectory(f).resolve("secret.txt"), "privateword");
        monitor.close();
        monitor = new Monitor(db, status::set);
        monitor.start(true);
        monitor.refresh(null);
        assertEquals(0, monitor.index.fileCount());
        assertTrue(monitor.index.search("privateword").isEmpty());
        assertTrue(monitor.index.search("old").isEmpty());
        assertThrows(IOException.class, () -> new dev.seekos.storage.SqliteIndexStore(db).refresh(f));
        assertEquals(0, monitor.index.fileCount());
    }

    @Test void rejectUnsupportedAndPreventOverlaps() throws Exception {
        monitor.start(true);
        Path source = Files.writeString(downloads.resolve("Class.java"), "class Example {}");
        Path invalid = Files.writeString(downloads.resolve("Unsupported.csv"), "data");
        assertThrows(IOException.class, () -> monitor.addFiles(List.of(source, invalid)));
        assertTrue(monitor.index.initialize().isEmpty());
        assertThrows(IOException.class, () -> monitor.addFiles(List.of(downloads)));
        monitor.addFiles(List.of(source));
        assertEquals(1, monitor.index.search("class:Example").size());
        assertThrows(IOException.class, () -> monitor.addFiles(List.of(source)));
        assertThrows(IOException.class, () -> monitor.add(List.of(downloads)));
        monitor.remove(source);
        monitor.add(List.of(downloads));
        assertThrows(IOException.class, () -> monitor.addFiles(List.of(source)));
        assertEquals(1, monitor.index.fileCount());
    }

    private void expect(String query, int count) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(18);
        do {
            if (status.get().label().startsWith("Watching") && monitor.index.search(query).size() == count) return;
            Thread.sleep(75);
        } while (System.nanoTime() < end);
        fail(query + " / " + status.get());
    }
}
