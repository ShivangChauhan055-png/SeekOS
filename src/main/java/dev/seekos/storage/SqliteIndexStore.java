package dev.seekos.storage;

import dev.seekos.search.FolderScanner;
import dev.seekos.search.TextIndex;
import dev.seekos.search.Tokenizer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

public final class SqliteIndexStore implements IndexStore {
    private static final String LOOKUP = """
            SELECT f.folder_id, f.relative_path, p.first_line
            FROM terms t
            JOIN postings p ON p.term_id = t.id
            JOIN files f ON f.id = p.file_id
            WHERE t.word = ?
            """;
    private final Path database;

    public SqliteIndexStore(Path database) {
        this.database = database.toAbsolutePath().normalize();
    }

    @Override
    public Refresh refresh(Path directory) throws IOException {
        var scanner = new FolderScanner();
        Path root = scanner.root(directory);
        if (Files.exists(database, NOFOLLOW_LINKS) && !Files.isRegularFile(database, NOFOLLOW_LINKS)) {
            throw new IOException("Choose a regular database file.");
        }
        Files.createDirectories(database.getParent());
        return transaction(true, db ->
                new FolderRefresh(db, scanner, database.toRealPath()).run(root));
    }

    @Override
    public List<TextIndex.Hit> search(String query) throws IOException {
        if (!Files.isRegularFile(database, NOFOLLOW_LINKS)) {
            throw new IOException("Database missing or not a regular file. Run index first.");
        }
        return transaction(false, db -> {
            var terms = Tokenizer.tokens(query);
            TextIndex matches = new TextIndex();
            boolean multipleRoots;
            try (var count = db.prepareStatement("SELECT 1 FROM folders LIMIT 1 OFFSET 1");
                 var rows = count.executeQuery()) {
                multipleRoots = rows.next();
            }
            try (var lookup = db.prepareStatement(LOOKUP)) {
                for (String term : terms) {
                    lookup.setString(1, term);
                    try (var rows = lookup.executeQuery()) {
                        if (!rows.next()) return List.of();
                        do {
                            Path path = Path.of(rows.getString("relative_path"));
                            if (multipleRoots) {
                                path = Path.of("folder-" + rows.getLong("folder_id")).resolve(path);
                            }
                            matches.addPosting(term, path, rows.getInt("first_line"));
                        } while (rows.next());
                    }
                }
            }
            return matches.searchTerms(terms);
        });
    }

    @FunctionalInterface
    private interface Operation<T> {
        T run(Connection db) throws SQLException, IOException;
    }

    /** Keep all query terms in one snapshot, and all refresh writes in one commit. */
    private <T> T transaction(boolean write, Operation<T> operation) throws IOException {
        String url = "jdbc:sqlite:" + database.toUri().toASCIIString() + (write ? "?mode=rwc" : "?mode=ro");
        try (Connection db = DriverManager.getConnection(url)) {
            try (var sql = db.createStatement()) {
                sql.execute("PRAGMA foreign_keys = ON");
            }
            db.setAutoCommit(false);
            try {
                IndexSchema.check(db, write);
                T result = operation.run(db);
                db.commit();
                return result;
            } catch (SQLException | IOException | RuntimeException failure) {
                try {
                    db.rollback();
                } catch (SQLException rollbackFailure) {
                    failure.addSuppressed(rollbackFailure);
                }
                throw failure;
            }
        } catch (SQLException failure) {
            throw new IOException("SQLite operation failed. Check the database format, locks and permissions.", failure);
        }
    }
}
