package dev.seekos.storage;

import dev.seekos.indexing.IndexingConfig;
import dev.seekos.indexing.IndexingStats;
import dev.seekos.search.SearchQuery;
import dev.seekos.search.SearchResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

public final class SqliteIndexStore implements IndexStore {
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

    /** All filters and snippets share the same read-only snapshot. */
    @Override
    public List<SearchResult> searchDetailed(String input) throws IOException {
        SearchQuery query = SearchQuery.parse(input);
        if (!Files.isRegularFile(database, NOFOLLOW_LINKS)) {
            throw new IOException("Database missing or not a regular file. Run index first.");
        }
        String url = "jdbc:sqlite:" + database.toUri().toASCIIString() + "?mode=ro";
        try (Connection db = DriverManager.getConnection(url)) {
            try (var sql = db.createStatement()) {
                sql.execute("PRAGMA foreign_keys = ON");
                sql.execute("PRAGMA busy_timeout = 2500");
            }
            db.setAutoCommit(false);
            try {
                int schema = IndexSchema.check(db, false);
                var result = new IndexedSearch(db, schema).find(query);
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
