package dev.seekos.storage;

import dev.seekos.search.SearchQuery;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.sql.DriverManager;
import java.text.Normalizer;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class CachePublicationTest {
    @TempDir Path temp;
    Path root, db;
    SqliteIndexStore writer;
    WorkspaceIndex reader;

    @BeforeEach void setup() throws Exception {
        db = temp.resolve("test.sqlite");
        root = Files.createDirectory(temp.resolve("My notes")).toRealPath();
        reader = new WorkspaceIndex(db);
        reader.initialize();
        writer = new SqliteIndexStore(db);
    }

    @Test void cachedMissCreateEditRenameDeleteAndFolderRemoval() throws Exception {
        reader.search("topic");
        assertTrue(reader.search("Topic").isEmpty());
        assertEquals(1, reader.cache().stats().hits());
        Path a = Files.writeString(root.resolve("é.md"), "topic");
        writer.refresh(root);
        assertEquals(1, reader.search("topic").size());
        FileTime time = Files.getLastModifiedTime(a);
        Files.writeString(a, "other");
        Files.setLastModifiedTime(a, time);
        writer.refresh(root);
        assertTrue(reader.search("topic").isEmpty());
        assertEquals("é.md", Normalizer.normalize(reader.search("other").getFirst().name(), Normalizer.Form.NFC));
        Path b = Files.move(a, root.resolve("New.md"));
        writer.refresh(root);
        assertEquals("New.md", reader.search("other").getFirst().name());
        Files.delete(b);
        writer.refresh(root);
        assertTrue(reader.search("other").isEmpty());
        Files.writeString(b, "other");
        writer.refresh(root);
        assertEquals(1, reader.search("other").size());
        reader.remove(root);
        assertTrue(reader.search("other").isEmpty());
        assertTrue(Files.exists(b));
    }

    @Test void registeringEvenAnEmptySecondRootChangesTheVirtualPrefix() throws Exception {
        Files.writeString(root.resolve("one.txt"), "topic");
        writer.refresh(root);
        assertEquals(1, reader.search("topic").getFirst().result().file().getNameCount());
        reader.register(List.of(Files.createDirectory(temp.resolve("another")).toRealPath()));
        assertEquals(2, reader.search("topic").getFirst().result().file().getNameCount());
        assertEquals(2, reader.cache().stats().misses());
    }

    @Test void unchangedScanRetainsHitsWhileMetadataUpdateInvalidates() throws Exception {
        var note = Files.writeString(root.resolve("one.txt"), "topic");
        writer.refresh(root);
        reader.search("topic");
        assertEquals(1, writer.refresh(root).unchanged());
        reader.search("topic");
        assertEquals(1, reader.cache().stats().hits());
        Files.setLastModifiedTime(note, FileTime.fromMillis(1234567890000L));
        writer.refresh(root);
        assertEquals(0, reader.cache().stats().entries());
        assertEquals(1, reader.search("topic").size());
    }

    @Test void abortedPostingWriteAndRejectedCatalogChangePreserveWarmResults() throws Exception {
        var note = Files.writeString(root.resolve("note.txt"), "before");
        writer.refresh(root);
        reader.search("before");
        long generation = reader.cache().indexRevision();
        try (var connection = DriverManager.getConnection("jdbc:sqlite:" + db.toUri().toASCIIString());
             var statement = connection.createStatement()) {
            statement.execute("CREATE TRIGGER reject BEFORE INSERT ON postings BEGIN SELECT RAISE(ABORT,'stop'); END");
        }
        Files.writeString(note, "after");
        assertThrows(IOException.class, () -> writer.refresh(root));
        assertThrows(IOException.class, () -> reader.register(List.of(temp.resolve("fresh"), root)));
        assertEquals(generation, reader.cache().indexRevision());
        assertEquals(1, reader.search("before").size());
        assertEquals(1, reader.cache().stats().hits());
        assertEquals(1, reader.search(SearchQuery.parse("before"), false).size());
        assertEquals(1, reader.cache().stats().hits());
        assertTrue(reader.search("after").isEmpty());
    }

    @Test void distinctWorkspaceAndHistoryOptOut() throws Exception {
        reader.search("topic");
        var second = new WorkspaceIndex(temp.resolve("second.sqlite"));
        second.initialize();
        second.register(List.of(root));
        assertEquals(1, reader.cache().stats().entries());
        reader.cache().setEnabled(false);
        reader.search("private");
        reader.search("private");
        assertEquals(0, reader.cache().stats().entries());
        assertEquals(1, reader.cache().stats().misses());
        assertEquals(0, second.cache().stats().hits());
    }
}
