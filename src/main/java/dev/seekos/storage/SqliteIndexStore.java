package dev.seekos.storage;

import dev.seekos.indexing.IndexingConfig;
import dev.seekos.indexing.IndexingStats;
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
        try (var writer = new DatabaseWriter(database, IndexingConfig.defaults(), new IndexingStats())) {
            return writer.refresh(directory);
        }
    }

    @Override
    public List<TextIndex.Hit> search(String query) throws IOException {
        if (!Files.isRegularFile(database, NOFOLLOW_LINKS)) {
            throw new IOException("Database missing or not a regular file. Run index first.");
        }
        return readSnapshot(db -> {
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

    /** All terms must see the same committed version. */
    private <T> T readSnapshot(Operation<T> operation) throws IOException {
        String url = "jdbc:sqlite:" + database.toUri().toASCIIString() + "?mode=ro";
        try (Connection db = DriverManager.getConnection(url)) {
            try (var sql = db.createStatement()) {
                sql.execute("PRAGMA foreign_keys = ON");
                sql.execute("PRAGMA busy_timeout = 2500");
            }
            db.setAutoCommit(false);
            try {
                IndexSchema.check(db, false);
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
