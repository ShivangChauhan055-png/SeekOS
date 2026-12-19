package dev.seekos.watch;

import dev.seekos.indexing.IndexingConfig;
import dev.seekos.storage.SqliteIndexStore;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import static dev.seekos.watch.IndexingService.State.*;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(55)
class IndexingServiceTest {
    @TempDir Path temp;
    private Path root, db;
    private SqliteIndexStore store;
    private IndexingService service;

    @BeforeEach void setup() throws IOException {
        root = Files.createDirectory(temp.resolve("Study notes")).toRealPath();
        db = temp.resolve("index.sqlite");
        store = new SqliteIndexStore(db);
    }

    private void start(List<Path> roots, int interval, Consumer<String> listener) throws Exception {
        service = new IndexingService(roots, db, new IndexingConfig(2, 4, 60, interval), listener);
        service.start();
        until(() -> service.state() == WATCHING);
    }

    private void start() throws Exception {
        start(List.of(root), 30, message -> {});
    }

    private void until(Callable<Boolean> condition) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (System.nanoTime() < deadline) {
            if (service.state() == FAILED) service.await();
            if (condition.call()) return;
            TimeUnit.MILLISECONDS.sleep(35);
        }
        fail("Deadline expired in " + service.state() + " " + service.statistics());
    }

    @AfterEach void shutdown() {
        if (service != null) service.close();
    }

    @Test void createModifyDeleteAndUnicode() throws Exception {
        start();
        Path file = Files.writeString(root.resolve("मेरी file.java"), "intro\nPriorityQueue");
        until(() -> store.search("PriorityQueue").size() == 1);
        assertEquals(2, store.search("PriorityQueue").getFirst().line());
        Files.writeString(file, "HashMap");
        until(() -> store.search("hashmap").size() == 1);
        assertTrue(store.search("PriorityQueue").isEmpty());
        Files.delete(file);
        until(() -> store.search("hashmap").isEmpty());
        assertTrue(service.statistics().events() > 0);
    }

    @Test void newSubdirectoryRenameMoveAndDirectoryRemoval() throws Exception {
        start();
        Path nested = Files.createDirectories(root.resolve("next/week"));
        Path file = Files.writeString(nested.resolve("one.txt"), "moved");
        until(() -> !store.search("moved").isEmpty());
        Path renamed = Files.move(file, nested.resolve("two.md"));
        until(() -> store.search("moved").stream().anyMatch(hit -> hit.file().endsWith("two.md")));
        Path relocated = Files.move(renamed, root.resolve("three.md"));
        until(() -> store.search("moved").stream().anyMatch(hit -> hit.file().equals(Path.of("three.md"))));
        Files.move(nested, temp.resolve("outside"));
        Files.delete(relocated);
        until(() -> store.search("moved").isEmpty());
    }

    @Test void rapidSavesAndEditorReplacementConverge() throws Exception {
        Path file = Files.writeString(root.resolve("editor.txt"), "old");
        start();
        for (int i = 0; i < 40; i++) Files.writeString(file, "intermediate" + i);
        Files.delete(file);
        Path staging = Files.writeString(root.resolve(".unsaved.tmp"), "finalword");
        Files.move(staging, file);
        Files.delete(Files.writeString(root.resolve("brief.txt"), "transientword"));
        until(() -> store.search("finalword").size() == 1);
        assertTrue(store.search("old").isEmpty());
        assertTrue(store.search("intermediate39").isEmpty());
        assertTrue(store.search("transientword").isEmpty());
    }

    @Test void detectsChangesDuringInitialIndexing() throws Exception {
        var first = new AtomicBoolean(true);
        var ready = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        service = new IndexingService(List.of(root), db, new IndexingConfig(2, 3, 40, 30), message -> {
            if (message.startsWith("INDEXING") && first.getAndSet(false)) {
                ready.countDown();
                try { resume.await(12, TimeUnit.SECONDS); }
                catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            }
        });
        service.start();
        try {
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            Files.writeString(root.resolve("during.txt"), "fresh");
            until(() -> service.statistics().events() > 0);
        } finally {
            resume.countDown();
        }
        until(() -> service.state() == WATCHING && store.search("fresh").size() == 1);
        assertTrue(service.statistics().superseded() > 0);
    }

    @Test void restartReconcilesOfflineChangesAndClosesThreads() throws Exception {
        Path old = Files.writeString(root.resolve("old.txt"), "offlineold");
        start();
        service.close();
        service.close();
        assertEquals(STOPPED, service.state());
        assertEquals(0, service.statistics().active());
        Files.delete(old);
        Files.writeString(root.resolve("another.txt"), "offlinenew");
        start();
        assertTrue(store.search("offlineold").isEmpty());
        assertEquals(1, store.search("offlinenew").size());
    }

    @Test void independentRootsAndExclusions() throws Exception {
        Path other = Files.createDirectory(temp.resolve("second"));
        for (var name : List.of(".git", ".idea", "build", "out", "node_modules", ".local-data", "target")) {
            Files.writeString(Files.createDirectory(root.resolve(name)).resolve("ignore.txt"), "secret");
        }
        Files.writeString(root.resolve("same.md"), "first");
        Files.writeString(other.resolve("same.md"), "second");
        start(List.of(root, other), 30, message -> {});
        assertTrue(store.search("secret").isEmpty());
        assertTrue(store.search("first second").isEmpty());
        Files.writeString(other.resolve("same.md"), "first");
        until(() -> store.search("first").size() == 2);
    }

    @Test void periodicReconciliationRestoresMissedDatabaseRecord() throws Exception {
        Files.writeString(root.resolve("a.md"), "restore");
        start(List.of(root), 1, message -> {});
        try (var connection = java.sql.DriverManager.getConnection("jdbc:sqlite:" + db.toUri());
             var sql = connection.createStatement()) {
            sql.execute("PRAGMA foreign_keys=ON");
            sql.executeUpdate("DELETE FROM files");
        }
        // No source event is generated. Only a timer can restore this record.
        until(() -> service.statistics().completed() >= 2 && store.search("restore").size() == 1);
    }

    @Test void unavailableRootPreservesDataAndRecoversWhenItReturns() throws Exception {
        Files.writeString(root.resolve("restore.txt"), "before");
        start(List.of(root), 1, message -> {});
        Path moved = Files.move(root, temp.resolve("away"));
        try {
            assertEquals(1, store.search("before").size());
            Files.writeString(moved.resolve("restore.txt"), "after");
        } finally {
            Files.move(moved, root);
        }
        until(() -> store.search("after").size() == 1);
    }

    @Test void badStartupIsObservableAndTerminates() throws Exception {
        service = new IndexingService(List.of(root.resolve("missing")), db, IndexingConfig.defaults(), s -> {});
        service.start();
        assertThrows(IOException.class, service::await);
        assertEquals(FAILED, service.state());
        assertFalse(Files.exists(db));
    }

    @Test void unreadableBytesPreserveOldMatchAndLaterSaveRepairsIt() throws Exception {
        Path file = Files.writeString(root.resolve("bad.md"), "lastgood");
        start();
        Files.write(file, new byte[]{(byte) 255});
        until(() -> service.statistics().failed() > 0);
        assertEquals(1, store.search("lastgood").size());
        Files.writeString(file, "recovered");
        until(() -> store.search("recovered").size() == 1);
        assertTrue(store.search("lastgood").isEmpty());
    }
}
