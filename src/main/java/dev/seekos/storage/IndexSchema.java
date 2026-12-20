package dev.seekos.storage;

import java.io.IOException;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

/** Only initialize an empty database. Never silently adopt another application's tables. */
final class IndexSchema {
    private static final int APP_ID = 0x53454B32; // SEK2
    private static final int VERSION = 2;

    private IndexSchema() {}

    static int check(Connection db, boolean allowCreate) throws SQLException, IOException {
        try (Statement sql = db.createStatement()) {
            int appId = scalar(sql, "PRAGMA application_id");
            int version = scalar(sql, "PRAGMA user_version");
            if (appId == APP_ID && version == VERSION) return VERSION;
            if (appId == APP_ID && version == 1) {
                if (!allowCreate) return 1;
                upgrade(sql);
                return VERSION;
            }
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
            upgrade(sql);
            return VERSION;
        }
    }

    /** Runs in the writer's schema transaction. Existing file IDs and keyword postings survive. */
    private static void upgrade(Statement sql) throws SQLException {
        sql.executeUpdate("ALTER TABLE files ADD COLUMN file_type TEXT NOT NULL DEFAULT ''");
        sql.executeUpdate("ALTER TABLE files ADD COLUMN analysis_state TEXT NOT NULL DEFAULT 'OK'");
        sql.executeUpdate("ALTER TABLE files ADD COLUMN pdf_profile TEXT NOT NULL DEFAULT ''");
        sql.executeUpdate("""
                UPDATE files SET file_type = CASE
                    WHEN lower(relative_path) LIKE '%.java' THEN 'java'
                    WHEN lower(relative_path) LIKE '%.md' THEN 'md'
                    ELSE 'txt' END
                """);
        sql.executeUpdate("UPDATE files SET analysis_state = 'PENDING' WHERE file_type = 'java'");
        sql.executeUpdate("CREATE INDEX files_by_type ON files(file_type, folder_id)");
        sql.executeUpdate("""
                CREATE TABLE java_symbols (
                    file_id INTEGER NOT NULL REFERENCES files(id) ON DELETE CASCADE,
                    category TEXT NOT NULL, name TEXT NOT NULL,
                    line INTEGER NOT NULL CHECK(line > 0),
                    PRIMARY KEY(file_id, category, name, line)
                ) WITHOUT ROWID
                """);
        sql.executeUpdate("CREATE INDEX symbols_lookup ON java_symbols(category, name, file_id, line)");
        sql.executeUpdate("""
                CREATE TABLE pdf_pages (
                    id INTEGER PRIMARY KEY,
                    file_id INTEGER NOT NULL REFERENCES files(id) ON DELETE CASCADE,
                    page_no INTEGER NOT NULL CHECK(page_no > 0),
                    body TEXT NOT NULL,
                    UNIQUE(file_id, page_no)
                )
                """);
        sql.executeUpdate("""
                CREATE TABLE page_postings (
                    term_id INTEGER NOT NULL REFERENCES terms(id) ON DELETE CASCADE,
                    page_id INTEGER NOT NULL REFERENCES pdf_pages(id) ON DELETE CASCADE,
                    PRIMARY KEY(term_id, page_id)
                ) WITHOUT ROWID
                """);
        sql.executeUpdate("CREATE INDEX postings_by_page ON page_postings(page_id)");
        sql.execute("PRAGMA user_version = " + VERSION);
    }

    private static int scalar(Statement sql, String query) throws SQLException {
        try (var row = sql.executeQuery(query)) {
            row.next();
            return row.getInt(1);
        }
    }
}
