package dev.seekos.storage;

import dev.seekos.search.FolderScanner;
import dev.seekos.search.Tokenizer;
import java.io.IOException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.*;

/** Reconcile exactly one selected root, inside the caller's transaction. */
final class FolderRefresh {
    private record StoredFile(long id, byte[] digest, long modifiedMillis) {}

    private final Connection db;
    private final FolderScanner scanner;
    private final Set<Path> excluded;

    FolderRefresh(Connection db, FolderScanner scanner, Path database) {
        this.db = db;
        this.scanner = scanner;
        excluded = Set.of(database, Path.of(database + "-journal"),
                Path.of(database + "-wal"), Path.of(database + "-shm"));
    }

    IndexStore.Refresh run(Path root) throws SQLException, IOException {
        long folder = folderId(root);
        var remaining = previousFiles(folder);
        int added = 0, changed = 0, skipped = 0, unchanged = 0;
        MessageDigest sha = sha256();

        for (Path file : scanner.completeListing(root)) {
            if (excluded.contains(file)) continue;
            String path = root.relativize(file).toString();
            // Even a failed read proves this path is present. Preserve its last good postings.
            StoredFile old = remaining.remove(path);
            FolderScanner.Source source;
            byte[] digest;
            Map<String, Integer> terms;
            try {
                source = scanner.read(file);
                digest = sha.digest(source.bytes());
                if (old != null && Arrays.equals(old.digest(), digest)) {
                    if (source.modifiedMillis() != old.modifiedMillis()) {
                        touch(old.id(), source.modifiedMillis());
                    }
                    unchanged++;
                    continue;
                }
                terms = Tokenizer.firstLines(source.lines());
            } catch (IOException readFailure) {
                skipped++;
                continue;
            }

            long id = saveFile(folder, path, source, digest);
            replacePostings(id, terms);
            if (old == null) added++;
            else changed++;
        }

        if (!remaining.isEmpty()) deleteFiles(remaining.values());
        if (changed > 0 || !remaining.isEmpty()) {
            try (var cleanup = db.prepareStatement("""
                    DELETE FROM terms WHERE NOT EXISTS
                    (SELECT 1 FROM postings WHERE term_id = terms.id)
                    """)) {
                cleanup.executeUpdate();
            }
        }
        return new IndexStore.Refresh(folder, added, changed, skipped, unchanged, remaining.size());
    }

    private long folderId(Path root) throws SQLException {
        try (var insert = db.prepareStatement("INSERT INTO folders(path) VALUES (?) ON CONFLICT(path) DO NOTHING");
             var select = db.prepareStatement("SELECT id FROM folders WHERE path = ?")) {
            insert.setString(1, root.toString());
            insert.executeUpdate();
            select.setString(1, root.toString());
            try (var rows = select.executeQuery()) {
                if (!rows.next()) throw new SQLException("Missing folder row.");
                return rows.getLong(1);
            }
        }
    }

    private Map<String, StoredFile> previousFiles(long folder) throws SQLException {
        Map<String, StoredFile> files = new HashMap<>();
        try (var select = db.prepareStatement(
                "SELECT relative_path, id, sha256, modified_ms FROM files WHERE folder_id = ?")) {
            select.setLong(1, folder);
            try (var rows = select.executeQuery()) {
                while (rows.next()) {
                    files.put(rows.getString(1), new StoredFile(rows.getLong(2), rows.getBytes(3), rows.getLong(4)));
                }
            }
        }
        return files;
    }

    private void touch(long id, long modified) throws SQLException {
        try (var update = db.prepareStatement("UPDATE files SET modified_ms = ? WHERE id = ?")) {
            update.setLong(1, modified);
            update.setLong(2, id);
            update.executeUpdate();
        }
    }

    private long saveFile(long folder, String path, FolderScanner.Source source, byte[] digest)
            throws SQLException {
        try (var upsert = db.prepareStatement("""
                INSERT INTO files(folder_id, relative_path, size_bytes, modified_ms, sha256)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT(folder_id, relative_path) DO UPDATE SET
                    size_bytes = excluded.size_bytes,
                    modified_ms = excluded.modified_ms,
                    sha256 = excluded.sha256
                RETURNING id
                """)) {
            upsert.setLong(1, folder);
            upsert.setString(2, path);
            upsert.setInt(3, source.bytes().length);
            upsert.setLong(4, source.modifiedMillis());
            upsert.setBytes(5, digest);
            try (var rows = upsert.executeQuery()) {
                if (!rows.next()) throw new SQLException("Missing file row.");
                return rows.getLong(1);
            }
        }
    }

    private void replacePostings(long file, Map<String, Integer> terms) throws SQLException {
        try (var clear = db.prepareStatement("DELETE FROM postings WHERE file_id = ?");
             var word = db.prepareStatement("INSERT INTO terms(word) VALUES (?) ON CONFLICT(word) DO NOTHING");
             var posting = db.prepareStatement("""
                     INSERT INTO postings(term_id, file_id, first_line)
                     VALUES ((SELECT id FROM terms WHERE word = ?), ?, ?)
                     """)) {
            clear.setLong(1, file);
            clear.executeUpdate();
            for (var entry : terms.entrySet()) {
                word.setString(1, entry.getKey());
                word.executeUpdate();
                posting.setString(1, entry.getKey());
                posting.setLong(2, file);
                posting.setInt(3, entry.getValue());
                posting.executeUpdate();
            }
        }
    }

    private void deleteFiles(Collection<StoredFile> deleted) throws SQLException {
        try (var delete = db.prepareStatement("DELETE FROM files WHERE id = ?")) {
            for (StoredFile file : deleted) {
                delete.setLong(1, file.id());
                delete.addBatch();
            }
            delete.executeBatch();
        }
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException("SHA-256 is required by Java 21.", unavailable);
        }
    }
}
