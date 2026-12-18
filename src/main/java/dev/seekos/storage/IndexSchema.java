package dev.seekos.storage;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Only initialize an empty database. Never silently adopt another application's tables. */
final class IndexSchema {
    private static final int APP_ID = 0x53454B32; // SEK2
    private static final int VERSION = 1;

    private IndexSchema() {}

    static void check(Connection db, boolean allowCreate) throws SQLException, IOException {
        try (Statement sql = db.createStatement()) {
            int appId = scalar(sql, "PRAGMA application_id");
            int version = scalar(sql, "PRAGMA user_version");
            if (appId == APP_ID && version == VERSION) return;
            if (!allowCreate || appId != 0 || version != 0 ||
                    scalar(sql, "SELECT count(*) FROM sqlite_schema") != 0) {
                throw new IOException("Not a supported SeekOS index. Choose a compatible database.");
            }
            sql.executeUpdate("""
                    CREATE TABLE folders (
                        id INTEGER PRIMARY KEY,
                        path TEXT NOT NULL UNIQUE
                    )
                    """);
            sql.executeUpdate("""
                    CREATE TABLE files (
                        id INTEGER PRIMARY KEY,
                        folder_id INTEGER NOT NULL REFERENCES folders(id) ON DELETE CASCADE,
                        relative_path TEXT NOT NULL,
                        size_bytes INTEGER NOT NULL CHECK (size_bytes >= 0),
                        modified_ms INTEGER NOT NULL,
                        sha256 BLOB NOT NULL CHECK (length(sha256) = 32),
                        UNIQUE (folder_id, relative_path)
                    )
                    """);
            sql.executeUpdate("""
                    CREATE TABLE terms (
                        id INTEGER PRIMARY KEY,
                        word TEXT NOT NULL UNIQUE
                    )
                    """);
            sql.executeUpdate("""
                    CREATE TABLE postings (
                        term_id INTEGER NOT NULL REFERENCES terms(id) ON DELETE CASCADE,
                        file_id INTEGER NOT NULL REFERENCES files(id) ON DELETE CASCADE,
                        first_line INTEGER NOT NULL CHECK (first_line > 0),
                        PRIMARY KEY (term_id, file_id)
                    ) WITHOUT ROWID
                    """);
            sql.executeUpdate("CREATE INDEX postings_by_file ON postings(file_id)");
            sql.execute("PRAGMA application_id = " + APP_ID);
            sql.execute("PRAGMA user_version = " + VERSION);
        }
    }

    private static int scalar(Statement sql, String query) throws SQLException {
        try (var row = sql.executeQuery(query)) {
            row.next();
            return row.getInt(1);
        }
    }
}
