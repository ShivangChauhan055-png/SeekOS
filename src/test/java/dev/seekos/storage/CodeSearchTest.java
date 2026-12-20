package dev.seekos.storage;

import dev.seekos.extract.DocumentData.Symbol;
import dev.seekos.indexing.IndexingConfig;
import dev.seekos.indexing.IndexingStats;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.*;
import java.sql.DriverManager;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CodeSearchTest {
    @TempDir Path temp;
    private Path root, db, source;
    private SqliteIndexStore store;

    @BeforeEach void setup() throws IOException {
        root = Files.createDirectory(temp.resolve("my notes"));
        db = temp.resolve("test.sqlite");
        store = new SqliteIndexStore(db);
        source = Files.writeString(root.resolve("Student.java"), """
                import java.util.HashMap;
                class Student {
                    HashMap<String,Integer> m = new HashMap<>();
                    int count() { return m.getOrDefault("x", 0); }
                }
                """);
    }

    @Test void fileLevelAndWithSpecificEvidence() throws Exception {
        Files.writeString(root.resolve("Other.java"), "class Other { HashMap data; }");
        store.refresh(root);
        var hits = store.searchDetailed("STUDENT uses:HashMap calls:getOrDefault type:JAVA");
        assertEquals(1, hits.size());
        var hit = hits.getFirst();
        assertEquals("Student.java", hit.fileName());
        assertEquals(3, hit.line());
        assertNull(hit.page());
        assertEquals(List.of(new Symbol("uses", "HashMap", 3), new Symbol("calls", "getOrDefault", 4)),
                hit.symbols());
        assertEquals(1, store.search("imports:java.util.HashMap").getFirst().line());
        assertEquals(2, store.search("class:Student method:count").getFirst().line());
        assertEquals(4, store.search("method:count").getFirst().line());
        assertTrue(store.search("calls:count").isEmpty());
        assertTrue(store.search("uses:hashmap").isEmpty());
        assertEquals(2, store.search("hashMAP").size());
    }

    @Test void plainAndAndTypeOnly() throws Exception {
        Files.writeString(root.resolve("notes.MD"), "search\nuse binary");
        Files.writeString(root.resolve("extra.txt"), "binary");
        store.refresh(root);
        assertEquals(1, store.search("binary search type:md").getFirst().line());
        assertTrue(store.search("binary search type:txt").isEmpty());
        assertEquals("extra.txt", store.searchDetailed("type:txt").getFirst().fileName());
        assertNull(store.searchDetailed("type:java").getFirst().line());
    }

    @Test void brokenSaveRemovesOldSymbolsAndRecovers() throws Exception {
        store.refresh(root);
        assertEquals(1, store.refresh(root).unchanged());
        Files.writeString(source, "class Student { void demo() { unfinished");
        assertEquals(1, store.refresh(root).changed());
        assertEquals(1, store.search("unfinished").size());
        assertTrue(store.search("class:Student").isEmpty());
        assertTrue(store.search("calls:getOrDefault").isEmpty());
        assertEquals("JAVA_TEXT_ONLY", scalar("SELECT analysis_state FROM files"));
        Files.writeString(source, "class Next {}");
        store.refresh(root);
        assertEquals(1, store.search("class:Next").size());
        assertTrue(store.search("unfinished").isEmpty());
        Files.delete(source);
        assertEquals(1, store.refresh(root).deleted());
        assertEquals("0", scalar("SELECT count(*) FROM java_symbols"));
    }

    @Test void parallelWorkersIsolateTreesAndRoots() throws Exception {
        Path other = Files.createDirectory(temp.resolve("other"));
        Files.copy(source, other.resolve("Student.java"));
        for (int i = 0; i < 40; i++) {
            Files.writeString(other.resolve(i + ".java"), "class C" + i + " { void run(){ start(); } }");
        }
        try (var writer = new DatabaseWriter(db, new IndexingConfig(4, 1, 60, 30), new IndexingStats())) {
            writer.refresh(root);
            assertEquals(41, writer.refresh(other).added());
            assertEquals(41, writer.refresh(other).unchanged());
        }
        assertEquals(40, store.search("calls:start method:run").size());
        assertEquals(1, store.search("class:C29 calls:start").size());
        var students = store.search("class:Student");
        assertEquals(2, students.size());
        assertNotEquals(students.getFirst().file(), students.getLast().file());
    }

    @Test void failedPublicationRestoresAllPreviousData() throws Exception {
        store.refresh(root);
        execute("CREATE TRIGGER stop BEFORE INSERT ON java_symbols BEGIN SELECT RAISE(ABORT,'fixture'); END");
        Files.writeString(source, "class Next {}");
        assertThrows(IOException.class, () -> store.refresh(root));
        assertEquals(1, store.search("class:Student hashmap").size());
        assertTrue(store.search("next").isEmpty());
        execute("DROP TRIGGER stop");
        assertEquals(1, store.refresh(root).changed());
    }

    // Retain actual digests, paths, old constraints and text rows while stripping v2 additions.
    private void legacyIndex() throws Exception {
        Files.writeString(root.resolve("keep.txt"), "keep");
        store.refresh(root);
        execute("DROP TABLE page_postings", "DROP TABLE pdf_pages", "DROP TABLE java_symbols",
                "DROP INDEX files_by_type", "ALTER TABLE files DROP COLUMN analysis_state",
                "ALTER TABLE files DROP COLUMN pdf_profile", "ALTER TABLE files DROP COLUMN file_type",
                "PRAGMA user_version = 1");
    }

    @Test void versionOneRemainsReadableAndReanalyzesEqualDigest() throws Exception {
        legacyIndex();
        String id = scalar("SELECT id FROM files WHERE relative_path='Student.java'");
        assertEquals(1, store.search("getOrDefault").size());
        assertThrows(IOException.class, () -> store.search("class:Student"));
        assertEquals("1", scalar("PRAGMA user_version"));
        var change = store.refresh(root);
        assertEquals(1, change.changed());
        assertEquals(1, change.unchanged());
        assertEquals("2", scalar("PRAGMA user_version"));
        assertEquals(id, scalar("SELECT id FROM files WHERE relative_path='Student.java'"));
        assertEquals(1, store.search("class:Student uses:HashMap").size());
        assertEquals(2, store.refresh(root).unchanged());
    }

    @Test void failedMigrationRollsBackDdl() throws Exception {
        legacyIndex();
        execute("CREATE TABLE pdf_pages(conflict TEXT)");
        assertThrows(IOException.class, () -> store.refresh(root));
        assertEquals("1", scalar("PRAGMA user_version"));
        assertEquals("0", scalar("SELECT count(*) FROM pragma_table_info('files') WHERE name='file_type'"));
        assertEquals(1, store.search("getOrDefault").size());
    }

    private void execute(String... statements) throws Exception {
        try (var dbh = DriverManager.getConnection("jdbc:sqlite:" + db); var sql = dbh.createStatement()) {
            for (String statement : statements) sql.execute(statement);
        }
    }

    private String scalar(String query) throws Exception {
        try (var dbh = DriverManager.getConnection("jdbc:sqlite:" + db); var sql = dbh.createStatement();
             var rows = sql.executeQuery(query)) {
            assertTrue(rows.next());
            return rows.getString(1);
        }
    }
}
