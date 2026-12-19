package dev.seekos.storage;

import dev.seekos.indexing.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.*;
import java.sql.DriverManager;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(40)
class DatabaseWriterTest {
    @TempDir Path temp;
    Path root, db, file;
    SqliteIndexStore store;
    IndexingStats stats = new IndexingStats();

    @BeforeEach void setup() throws Exception {
        root = Files.createDirectory(temp.resolve("My Documents")).toRealPath();
        db = temp.resolve("db.sqlite");
        file = Files.writeString(root.resolve("test.txt"), "original");
        store = new SqliteIndexStore(db);
        store.refresh(root);
    }

    @Test void newerEditInvalidatesAlreadyStagedGeneration() throws Exception {
        Files.writeString(file, "intermediate");
        AtomicInteger checks = new AtomicInteger();
        var batch = new DatabaseWriter.Batch(root, 10, Map.of(), () -> checks.incrementAndGet() < 4);
        try (var writer = new DatabaseWriter(db, IndexingConfig.defaults(), stats)) {
            assertThrows(IOException.class, () -> writer.submit(batch));
            assertEquals(4, checks.get());
            assertEquals(1, store.search("original").size());
            assertTrue(store.search("intermediate").isEmpty());
            Files.writeString(file, "latest");
            writer.refresh(root);
            assertEquals(1, store.search("latest").size());
        }
    }

    @Test void anotherProcessCommitDuringStagingCannotBeOverwritten() throws Exception {
        Files.writeString(file, "obsolete");
        var count = new AtomicInteger();
        var batch = new DatabaseWriter.Batch(root, 10, Map.of(), () -> {
            if (count.incrementAndGet() == 2) {
                try {
                    Files.writeString(file, "newer");
                    store.refresh(root);
                } catch (IOException e) {
                    throw new AssertionError(e);
                }
            }
            return true;
        });
        try (var writer = new DatabaseWriter(db, IndexingConfig.defaults(), stats)) {
            assertThrows(IOException.class, () -> writer.submit(batch));
            assertEquals(1, store.search("newer").size());
            assertTrue(store.search("obsolete").isEmpty());
        }
    }

    @Test void separateReadersSeeOnlyCommittedRowsWhileWriteTransactionIsOpen() throws Exception {
        Files.writeString(file, "replaced");
        var ready = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        AtomicInteger checks = new AtomicInteger();
        var batch = new DatabaseWriter.Batch(root, 11, Map.of(), () -> {
            if (checks.incrementAndGet() == 4) {
                ready.countDown();
                try { return release.await(10, TimeUnit.SECONDS); }
                catch (InterruptedException e) { return false; }
            }
            return true;
        });
        try (var executor = Executors.newSingleThreadExecutor();
             var writer = new DatabaseWriter(db, IndexingConfig.defaults(), stats)) {
            var pending = executor.submit(() -> writer.submit(batch));
            try {
                assertTrue(ready.await(5, TimeUnit.SECONDS));
                assertEquals(1, store.search("original").size());
                assertTrue(store.search("replaced").isEmpty());
            } finally {
                release.countDown();
            }
            assertEquals(1, pending.get(5, TimeUnit.SECONDS).changed());
            assertEquals(1, store.search("replaced").size());
        }
    }

    @Test void smallQueuesAndWorkerCountsGiveIdenticalResults() throws Exception {
        for (int i = 0; i < 1000; i++) Files.writeString(root.resolve("data " + i + ".md"), "key\nvalue " + i);
        var expected = new dev.seekos.search.FolderScanner().scan(root).index().search("value key");
        for (int threads : List.of(1, 2, 4)) {
            var path = temp.resolve("test" + threads + ".sqlite");
            try (var writer = new DatabaseWriter(path, new IndexingConfig(threads, 1, 50, 10), stats)) {
                assertEquals(1001, writer.refresh(root).added());
                assertEquals(expected, new SqliteIndexStore(path).search("value key"));
                assertEquals(1001, stats.snapshot().indexedFiles());
                assertNotNull(stats.snapshot().lastCommit());
            }
            try (var connection = DriverManager.getConnection("jdbc:sqlite:" + path.toUri());
                 var sql = connection.createStatement(); var rows = sql.executeQuery("PRAGMA integrity_check")) {
                assertEquals("ok", rows.getString(1));
            }
        }
    }

    @Test void deleteHintChecksForRecreationBeforeRemoving() throws Exception {
        Files.writeString(file, "recreated");
        var batch = new DatabaseWriter.Batch(root, 1, Map.of(file, IndexingTask.Operation.DELETE), () -> true);
        try (var writer = new DatabaseWriter(db, IndexingConfig.defaults(), stats)) {
            assertEquals(1, writer.submit(batch).changed());
            assertEquals(1, store.search("recreated").size());
        }
    }
}
