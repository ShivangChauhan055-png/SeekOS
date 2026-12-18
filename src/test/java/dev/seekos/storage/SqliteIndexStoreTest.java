package dev.seekos.storage;

import dev.seekos.search.FolderScanner;
import dev.seekos.search.TextIndex;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SqliteIndexStoreTest {
    @TempDir Path temp;
    private Path root;
    private Path db;
    private IndexStore store;

    @BeforeEach void setup() throws IOException {
        root = Files.createDirectory(temp.resolve("notes"));
        db = temp.resolve("data/index.sqlite");
        store = new SqliteIndexStore(db);
    }

    private Connection open() throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + db.toUri().toASCIIString());
    }

    private void execute(String sql) throws SQLException {
        try (var connection = open(); var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private String scalar(String sql) throws SQLException {
        try (var connection = open(); var statement = connection.createStatement();
             var rows = statement.executeQuery(sql)) {
            assertTrue(rows.next());
            return rows.getString(1);
        }
    }

    @Test void reopensWithoutTheSourceTree() throws Exception {
        Files.writeString(root.resolve("A.txt"), "Introduction\nBinary\nsearch");
        store.refresh(root);
        Files.move(root, temp.resolve("offline"));
        assertEquals(List.of(new TextIndex.Hit(Path.of("A.txt"), 2)),
                new SqliteIndexStore(db).search("SEARCH, binary binary"));
    }

    @Test void repeatDoesNotRewriteOrDuplicatePostings() throws Exception {
        Files.writeString(root.resolve("A.txt"), "alpha Alpha\nalpha beta");
        Files.writeString(root.resolve("B.txt"), "beta");
        assertEquals(new IndexStore.Refresh(1, 2, 0, 0, 0, 0), store.refresh(root));
        execute("CREATE TRIGGER no_rewrite BEFORE DELETE ON postings BEGIN SELECT RAISE(ABORT,'rewrite'); END");
        assertEquals(new IndexStore.Refresh(1, 0, 0, 0, 2, 0), store.refresh(root.resolve(".")));
        assertEquals("1", scalar("SELECT count(*) FROM folders"));
        assertEquals("2", scalar("SELECT count(*) FROM files"));
        assertEquals("2", scalar("SELECT count(*) FROM terms"));
        assertEquals("3", scalar("SELECT count(*) FROM postings"));
        assertEquals("0", scalar("SELECT count(*) FROM pragma_foreign_key_check"));
        assertEquals("ok", scalar("PRAGMA integrity_check"));
        assertThrows(SQLException.class, () -> execute("INSERT INTO postings SELECT * FROM postings"));
        assertEquals(1, store.search("alpha").getFirst().line());
    }

    @Test void matchesPhaseOneIncludingUnicodeAcrossLinesAndWholeTokens() throws Exception {
        Path nested = Files.createDirectory(root.resolve("My notes हिन्दी"));
        Files.writeString(nested.resolve("आँकड़े 01.TXT"), "Intro\nनमस्ते\nSearch\nbinary binary");
        Files.writeString(root.resolve("x.java"), "String key_name;\nsearch binary");
        Files.writeString(root.resolve("y.md"), "search\nनमस्ते");
        var memory = new FolderScanner().scan(root).index();
        store = new SqliteIndexStore(temp.resolve("डेटा #1's/index 100%.sqlite"));
        assertEquals(3, store.refresh(root).added());
        for (String q : List.of("नमस्ते", "Binary SEARCH search", "search नमस्ते", "key_NAME", "key",
                "bin", "!!", "", "missing search", "x' OR '1'='1")) {
            assertEquals(memory.search(q), store.search(q), q);
        }
    }

    @Test void detectsSameSizeSameTimestampEditAndUpdatesLine() throws Exception {
        Path file = Files.writeString(root.resolve("a.txt"), "alpha\nkeep");
        var time = Files.getLastModifiedTime(file);
        store.refresh(root);
        String id = scalar("SELECT id FROM files");
        Files.writeString(file, "keep\nbravo");
        Files.setLastModifiedTime(file, time);
        assertEquals(new IndexStore.Refresh(1, 0, 1, 0, 0, 0), store.refresh(root));
        assertEquals(id, scalar("SELECT id FROM files"));
        assertTrue(store.search("alpha").isEmpty());
        assertEquals(1, store.search("keep").getFirst().line());
        assertEquals(2, store.search("bravo").getFirst().line());
        assertEquals("2", scalar("SELECT count(*) FROM terms"));
    }

    @Test void timestampOnlyChangeUpdatesMetadata() throws Exception {
        Path file = Files.writeString(root.resolve("a.txt"), "alpha");
        store.refresh(root);
        Files.setLastModifiedTime(file, FileTime.fromMillis(1_700_000_000_000L));
        assertEquals(1, store.refresh(root).unchanged());
        assertEquals(Long.toString(Files.getLastModifiedTime(file).toMillis()),
                scalar("SELECT modified_ms FROM files"));
    }

    @Test void reconcilesMixedChangesAndKeepsSharedWords() throws Exception {
        Path deleted = Files.writeString(root.resolve("a.md"), "orphan shared");
        Path edited = Files.writeString(root.resolve("b.md"), "formerly");
        Files.writeString(root.resolve("c.md"), "shared");
        store.refresh(root);
        Files.delete(deleted);
        Files.writeString(edited, "");
        Files.writeString(root.resolve("d.md"), "new");
        Files.write(root.resolve("bad.md"), new byte[]{(byte) 0xff});
        assertEquals(new IndexStore.Refresh(1, 1, 1, 1, 1, 1), store.refresh(root));
        assertTrue(store.search("formerly").isEmpty());
        assertTrue(store.search("orphan").isEmpty());
        assertEquals(1, store.search("shared").size());
        assertEquals(1, store.search("new").size());
        assertEquals("3", scalar("SELECT count(*) FROM files"));
        assertEquals("2", scalar("SELECT count(*) FROM postings"));
        assertEquals("2", scalar("SELECT count(*) FROM terms"));
    }

    @Test void emptyDirectoryIsAValidSnapshot() throws Exception {
        assertEquals(new IndexStore.Refresh(1, 0, 0, 0, 0, 0), store.refresh(root));
        Path file = Files.writeString(root.resolve("single.txt"), "alone");
        store.refresh(root);
        Files.delete(file);
        assertEquals(1, store.refresh(root).deleted());
        assertTrue(store.search("alone").isEmpty());
        assertEquals("0", scalar("SELECT count(*) FROM terms"));
    }

    @Test void missingOrInvalidRootNeverPurgesTheCommittedIndex() throws Exception {
        Files.writeString(root.resolve("a.txt"), "retained");
        store.refresh(root);
        Files.move(root, temp.resolve("renamed"));
        assertThrows(IOException.class, () -> store.refresh(root));
        Files.writeString(root, "not a directory");
        assertThrows(IOException.class, () -> store.refresh(root));
        assertEquals(1, store.search("retained").size());
    }

    @Test void missingDatabaseIsNotCreatedBySearch() {
        assertThrows(IOException.class, () -> store.search("word"));
        assertFalse(Files.exists(db.getParent()));
    }

    @Test void failedReadKeepsLastGoodVersionUntilNextSuccessfulRead() throws Exception {
        Path file = Files.writeString(root.resolve("a.txt"), "saved");
        store.refresh(root);
        Files.write(file, new byte[]{(byte) 0xff});
        Files.write(root.resolve("huge.md"), new byte[2 * 1024 * 1024 + 1]);
        assertEquals(new IndexStore.Refresh(1, 0, 0, 2, 0, 0), store.refresh(root));
        assertEquals(1, store.search("saved").size());
        Files.writeString(file, "fixed");
        assertEquals(1, store.refresh(root).changed());
        assertTrue(store.search("saved").isEmpty());
        assertEquals(1, store.search("fixed").size());
    }

    @Test void sameRelativeNameAcrossRootsDoesNotCreateFalseAndMatches() throws Exception {
        Path other = Files.createDirectory(temp.resolve("other"));
        Path file = Files.writeString(root.resolve("same.txt"), "one both");
        Files.writeString(other.resolve("same.txt"), "two both");
        store.refresh(root);
        store.refresh(other);
        assertTrue(store.search("one two").isEmpty());
        assertEquals(List.of(new TextIndex.Hit(Path.of("folder-1", "same.txt"), 1),
                new TextIndex.Hit(Path.of("folder-2", "same.txt"), 1)), store.search("both"));
        Files.delete(file);
        assertEquals(1, store.refresh(root).deleted());
        assertEquals(1, store.search("two both").size());
        assertEquals("2", scalar("SELECT count(*) FROM folders"));
    }

    @Test void rollbackRestoresMetadataAndPostingsAfterPartialWrite() throws Exception {
        Path file = Files.writeString(root.resolve("a.md"), "original");
        store.refresh(root);
        String before = scalar("SELECT hex(sha256) FROM files");
        execute("""
                CREATE TRIGGER fail_write BEFORE INSERT ON postings
                BEGIN SELECT RAISE(ABORT, 'intentional failure'); END
                """);
        Files.writeString(file, "replacement value");
        IOException error = assertThrows(IOException.class, () -> store.refresh(root));
        assertInstanceOf(SQLException.class, error.getCause());
        assertEquals(before, scalar("SELECT hex(sha256) FROM files"));
        assertEquals("1", scalar("SELECT count(*) FROM terms"));
        assertEquals(1, new SqliteIndexStore(db).search("original").size());
        assertTrue(store.search("replacement").isEmpty());
        execute("DROP TRIGGER fail_write");
        assertEquals(1, store.refresh(root).changed());
        assertEquals(1, store.search("replacement").size());
    }

    @Test void refusesNewerSchemaAndUnrelatedDatabase() throws Exception {
        Files.createDirectories(db.getParent());
        execute("CREATE TABLE unrelated(value TEXT)");
        assertThrows(IOException.class, () -> store.refresh(root));
        assertEquals("1", scalar("SELECT count(*) FROM sqlite_schema"));
        execute("DROP TABLE unrelated");
        store.refresh(root);
        execute("PRAGMA user_version = 99");
        assertThrows(IOException.class, () -> store.search("a"));
        assertThrows(IOException.class, () -> store.refresh(root));
        assertEquals("99", scalar("PRAGMA user_version"));
    }

    @Test void excludesTheDatabaseEvenWithAnIndexableExtension() throws Exception {
        store = new SqliteIndexStore(root.resolve("db.txt"));
        Files.writeString(root.resolve("good.java"), "HashMap");
        Files.writeString(root.resolve(".hidden.md"), "secret");
        Files.writeString(root.resolve("doc.pdf"), "secret");
        Files.writeString(Files.createDirectory(root.resolve("target")).resolve("a.md"), "secret");
        assertEquals(new IndexStore.Refresh(1, 1, 0, 0, 0, 0), store.refresh(root));
        assertEquals(new IndexStore.Refresh(1, 0, 0, 0, 1, 0), store.refresh(root));
        assertTrue(store.search("secret").isEmpty());
    }
}
