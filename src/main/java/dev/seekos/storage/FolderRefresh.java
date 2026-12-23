package dev.seekos.storage;

import dev.seekos.indexing.*;
import dev.seekos.extract.DocumentData;
import dev.seekos.extract.PdfLimits;
import static dev.seekos.storage.DocumentStage.update;
import dev.seekos.search.FolderScanner;

import java.io.IOException;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

import static dev.seekos.indexing.IndexingTask.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/** The writer stages a batch in private TEMP tables, then publishes it atomically. */
final class FolderRefresh {
    private final Path database;
    private final FilePipeline pipeline;
    private final IndexingStats stats;
    private final FolderScanner scanner = new FolderScanner();
    private final String pdfProfile = PdfLimits.configured().toString();
    private int added, changed, skipped, unchanged, deleted;

    FolderRefresh(Path database, FilePipeline pipeline, IndexingStats stats) {
        this.database = database;
        this.pipeline = pipeline;
        this.stats = stats;
    }

    IndexStore.Refresh run(DatabaseWriter.Batch batch, boolean singleFile) throws IOException, InterruptedException {
        long start = System.nanoTime();
        Path root = scanner.root(singleFile ? batch.root().getParent() : batch.root());
        Path source = singleFile ? batch.root() : root;
        if (singleFile && (!batch.full() || !root.equals(source.getParent()) || !FolderScanner.supported(source)))
            throw new IOException("Invalid file selection.");
        if (!batch.full() && !root.equals(batch.root())) throw new IOException("Watch root changed.");
        if (Files.exists(database, NOFOLLOW_LINKS) && !Files.isRegularFile(database, NOFOLLOW_LINKS)) {
            throw new IOException("Choose a regular database file.");
        }
        Files.createDirectories(database.getParent());
        try (Connection db = DriverManager.getConnection("jdbc:sqlite:" + database.toUri().toASCIIString())) {
            initialize(db);
            long version = scalar(db, "PRAGMA data_version");
            long folder = folderId(db, source);
            if (folder != 0 && scalar(db, "SELECT count(*) FROM sqlite_schema WHERE name='file_sources'") != 0) {
                boolean registeredFile = scalar(db, "SELECT count(*) FROM file_sources WHERE folder_id=" + folder) != 0;
                if (registeredFile != singleFile) throw new IOException("The selected source type changed.");
            } else if (singleFile) throw new IOException("File is no longer registered.");
            Path actualDb = database.toRealPath();
            List<Path> paths;
            if (singleFile) {
                paths = new ArrayList<>();
                // An absent file reconciles to zero rows. Never enumerate its parent.
                if (!Files.notExists(source, NOFOLLOW_LINKS)) paths.add(source);
            } else {
                paths = batch.full() ? scanner.completeListing(root) : new ArrayList<>(batch.changes().keySet());
            }
            paths.removeIf(file -> FolderScanner.databaseFile(file, actualDb));
            var previous = metadata(db, folder, root, paths, batch.full());
            batch.validate();
            stage(db, batch, root, paths, previous);
            batch.validate();
            if (!scanner.root(root).equals(root)) throw new IOException("Root changed during indexing.");
            long total = scalar(db, "SELECT count(*) FROM files") + added - deleted;
            boolean dirty = folder == 0 || scalar(db, "SELECT EXISTS(SELECT 1 FROM delta)") != 0;
            var result = publish(db, batch, source, version);
            if (dirty) ResultCache.committed(actualDb);
            stats.committed(total, paths.size(), System.nanoTime() - start);
            return result;
        } catch (SQLException failure) {
            throw new IOException("SQLite update failed. Check database format, locks and permissions.", failure);
        }
    }

    private void initialize(Connection db) throws SQLException, IOException {
        try (var sql = db.createStatement()) {
            sql.execute("PRAGMA foreign_keys = ON");
            sql.execute("PRAGMA busy_timeout = 2500");
            db.setAutoCommit(false);
            try {
                IndexSchema.check(db, true);
                db.commit();
            } catch (SQLException | IOException failure) {
                db.rollback();
                throw failure;
            }
            db.setAutoCommit(true);
            sql.execute("PRAGMA journal_mode = WAL");
            sql.execute("PRAGMA temp_store = FILE");
            sql.execute("CREATE TEMP TABLE delta(path TEXT PRIMARY KEY, kind TEXT, size INTEGER, mtime INTEGER, hash BLOB, type TEXT, analysis TEXT, profile TEXT)");
            DocumentStage.create(sql);
            sql.execute("CREATE TEMP TABLE tokens(path TEXT, word TEXT, line INTEGER)");
        }
    }

    private record Previous(byte[] digest, long modified) {}

    private Map<String, Previous> metadata(Connection db, long folder, Path root, List<Path> paths, boolean full)
            throws SQLException {
        var previous = new HashMap<String, Previous>();
        if (folder == 0) return previous;
        String sql = "SELECT relative_path, sha256, modified_ms, file_type, analysis_state, pdf_profile FROM files WHERE folder_id = ?"
                + (full ? "" : " AND relative_path = ?");
        try (var query = db.prepareStatement(sql)) {
            query.setLong(1, folder);
            for (int i = 0; i < (full ? 1 : paths.size()); i++) {
                if (!full) query.setString(2, root.relativize(paths.get(i)).toString());
                try (var rows = query.executeQuery()) {
                    while (rows.next()) {
                        // A pending legacy Java row needs one AST pass even if its bytes are unchanged.
                        boolean pending = "PENDING".equals(rows.getString(5))
                                || ("pdf".equals(rows.getString(4)) && !pdfProfile.equals(rows.getString(6)));
                        byte[] digest = pending ? new byte[0] : rows.getBytes(2);
                        previous.put(rows.getString(1), new Previous(digest, rows.getLong(3)));
                    }
                }
            }
        }
        return previous;
    }

    private void stage(Connection db, DatabaseWriter.Batch batch, Path root,
                       List<Path> paths, Map<String, Previous> previous) throws SQLException, InterruptedException {
        var tasks = paths.stream().map(file -> {
            Previous old = previous.get(root.relativize(file).toString());
            Operation op = batch.changes().getOrDefault(file, Operation.REINDEX);
            return new IndexingTask(root, file, op, batch.generation(), old == null ? null : old.digest());
        });
        try (var delta = db.prepareStatement("INSERT INTO delta VALUES(?, ?, ?, ?, ?, ?, ?, ?)");
             var token = db.prepareStatement("INSERT INTO tokens VALUES(?, ?, ?)");
             var remove = db.prepareStatement("INSERT INTO delta(path, kind) VALUES(?, 'delete')")) {
            pipeline.run(tasks.iterator(), result -> {
                if (result.task().generation() != batch.generation()) throw new SQLException("Stale task.");
                String path = root.relativize(result.task().file()).toString();
                Previous old = previous.remove(path);
                switch (result.status()) {
                    case SKIPPED -> { skipped++; return; }
                    case REJECTED, ABSENT -> {
                        if (old != null) markDeleted(remove, path);
                        return;
                    }
                    case UNCHANGED -> {
                        unchanged++;
                        if (result.modified() == old.modified()) return;
                    }
                    case NEW -> added++;
                    case CHANGED -> changed++;
                }
                delta.setString(1, path);
                delta.setString(2, result.status() == Status.UNCHANGED ? "touch" : "replace");
                delta.setLong(3, result.size());
                delta.setLong(4, result.modified());
                delta.setBytes(5, result.hash());
                String type = DocumentData.type(path);
                delta.setString(6, type);
                delta.setString(7, result.data().state().name());
                delta.setString(8, type.equals("pdf") ? pdfProfile : "");
                delta.executeUpdate();
                DocumentStage.stage(db, path, result.data());
                for (var word : result.words().entrySet()) {
                    if (Thread.currentThread().isInterrupted()) throw new SQLException("Cancelled.");
                    token.setString(1, path);
                    token.setString(2, word.getKey());
                    token.setInt(3, word.getValue());
                    token.executeUpdate();
                }
            });
            // Only a successful full listing proves that unobserved paths were removed.
            if (batch.full()) {
                for (String path : previous.keySet()) markDeleted(remove, path);
            }
        }
    }

    private void markDeleted(PreparedStatement remove, String path) throws SQLException {
        remove.setString(1, path);
        remove.executeUpdate();
        deleted++;
    }

    private IndexStore.Refresh publish(Connection db, DatabaseWriter.Batch batch, Path root, long version)
            throws SQLException, IOException {
        db.setAutoCommit(false);
        try {
            // Acquire the write lock before comparing our original connection-local data_version.
            try (var insert = db.prepareStatement("INSERT INTO folders(path) VALUES (?) ON CONFLICT(path) DO NOTHING")) {
                insert.setString(1, root.toString());
                insert.executeUpdate();
            }
            if (scalar(db, "PRAGMA data_version") != version) {
                throw new IOException("Another process updated the index. Retry the refresh.");
            }
            batch.validate();
            long folder = folderId(db, root);
            apply(db, folder);
            batch.validate();
            db.commit();
            return new IndexStore.Refresh(folder, added, changed, skipped, unchanged, deleted);
        } catch (SQLException | IOException | RuntimeException failure) {
            try {
                db.rollback();
            } catch (SQLException error) {
                failure.addSuppressed(error);
            }
            throw failure;
        }
    }

    private void apply(Connection db, long folder) throws SQLException {
        if (deleted > 0) {
            update(db, folder, """
                    DELETE FROM files WHERE folder_id = ? AND relative_path IN
                    (SELECT path FROM delta WHERE kind = 'delete')
                    """);
        }
        update(db, folder, """
                INSERT INTO files(folder_id, relative_path, size_bytes, modified_ms, sha256, file_type, analysis_state, pdf_profile)
                SELECT ?, path, size, mtime, hash, type, analysis, profile FROM delta WHERE kind <> 'delete'
                ON CONFLICT(folder_id, relative_path) DO UPDATE SET
                    size_bytes = excluded.size_bytes, modified_ms = excluded.modified_ms, sha256 = excluded.sha256,
                    file_type = excluded.file_type, pdf_profile = excluded.pdf_profile,
                    analysis_state = CASE WHEN files.sha256 = excluded.sha256 AND files.analysis_state <> 'PENDING'
                        AND files.pdf_profile = excluded.pdf_profile THEN files.analysis_state ELSE excluded.analysis_state END
                """);
        if (changed > 0) {
            update(db, folder, """
                    DELETE FROM postings WHERE file_id IN (
                        SELECT id FROM files WHERE folder_id = ? AND relative_path IN
                        (SELECT path FROM delta WHERE kind = 'replace'))
                    """);
        }
        if (added + changed > 0) {
            try (var words = db.prepareStatement(
                    "INSERT INTO terms(word) SELECT word FROM tokens UNION SELECT word FROM page_words WHERE true ON CONFLICT(word) DO NOTHING")) {
                words.executeUpdate();
            }
            DocumentStage.replace(db, folder);
            update(db, folder, """
                    INSERT INTO postings(term_id, file_id, first_line)
                    SELECT t.id, f.id, x.line FROM tokens x
                    JOIN terms t ON t.word = x.word
                    JOIN files f ON f.folder_id = ? AND f.relative_path = x.path
                    """);
        }
        if (changed + deleted > 0) {
            try (var cleanup = db.prepareStatement("""
                    DELETE FROM terms WHERE NOT EXISTS (SELECT 1 FROM postings WHERE term_id = terms.id)
                        AND NOT EXISTS (SELECT 1 FROM page_postings WHERE term_id = terms.id)
                    """)) {
                cleanup.executeUpdate();
            }
        }
    }

    private long folderId(Connection db, Path root) throws SQLException {
        try (var query = db.prepareStatement("SELECT id FROM folders WHERE path = ?")) {
            query.setString(1, root.toString());
            try (var rows = query.executeQuery()) {
                return rows.next() ? rows.getLong(1) : 0;
            }
        }
    }

    private long scalar(Connection db, String sql) throws SQLException {
        try (var query = db.createStatement(); var rows = query.executeQuery(sql)) {
            if (!rows.next()) throw new SQLException("Missing SQLite response.");
            return rows.getLong(1);
        }
    }
}
