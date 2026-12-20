package dev.seekos.storage;

import dev.seekos.extract.DocumentData;
import java.sql.*;

/** The existing writer owns these connection-local tables and the final publication transaction. */
final class DocumentStage {
    private DocumentStage() {}

    static void create(Statement sql) throws SQLException {
        sql.execute("CREATE TEMP TABLE symbols(path TEXT, category TEXT, name TEXT, line INTEGER)");
        sql.execute("CREATE TEMP TABLE pages(path TEXT, number INTEGER, body TEXT)");
        sql.execute("CREATE TEMP TABLE page_words(path TEXT, number INTEGER, word TEXT)");
    }

    static void stage(Connection db, String path, DocumentData data) throws SQLException {
        if (!data.symbols().isEmpty()) {
            try (var insert = db.prepareStatement("INSERT INTO symbols VALUES(?, ?, ?, ?)")) {
                insert.setString(1, path);
                for (var symbol : data.symbols()) {
                    checkCancelled();
                    insert.setString(2, symbol.category());
                    insert.setString(3, symbol.name());
                    insert.setInt(4, symbol.line());
                    insert.executeUpdate();
                }
            }
        }
        if (data.pages().isEmpty()) return;
        try (var page = db.prepareStatement("INSERT INTO pages VALUES(?, ?, ?)");
             var word = db.prepareStatement("INSERT INTO page_words VALUES(?, ?, ?)")) {
            page.setString(1, path);
            word.setString(1, path);
            for (var item : data.pages()) {
                page.setInt(2, item.number());
                page.setString(3, item.text());
                page.executeUpdate();
                word.setInt(2, item.number());
                for (String term : item.words()) {
                    checkCancelled();
                    word.setString(3, term);
                    word.executeUpdate();
                }
            }
        }
    }

    private static void checkCancelled() throws SQLException {
        if (Thread.currentThread().isInterrupted()) throw new SQLException("Staging cancelled.");
    }

    static void replace(Connection db, long folder) throws SQLException {
        update(db, folder, """
                DELETE FROM java_symbols WHERE file_id IN (
                    SELECT f.id FROM files f JOIN delta d ON d.path=f.relative_path
                    WHERE f.folder_id=? AND d.kind='replace')
                """);
        update(db, folder, """
                DELETE FROM pdf_pages WHERE file_id IN (
                    SELECT f.id FROM files f JOIN delta d ON d.path=f.relative_path
                    WHERE f.folder_id=? AND d.kind='replace')
                """);
        update(db, folder, """
                INSERT INTO java_symbols(file_id, category, name, line)
                SELECT f.id, s.category, s.name, s.line FROM symbols s
                JOIN files f ON f.folder_id=? AND f.relative_path=s.path
                """);
        update(db, folder, """
                INSERT INTO pdf_pages(file_id, page_no, body)
                SELECT f.id, p.number, p.body FROM pages p
                JOIN files f ON f.folder_id=? AND f.relative_path=p.path
                """);
        update(db, folder, """
                INSERT INTO page_postings(term_id, page_id)
                SELECT t.id, p.id FROM page_words w JOIN terms t ON t.word=w.word
                JOIN files f ON f.folder_id=? AND f.relative_path=w.path
                JOIN pdf_pages p ON p.file_id=f.id AND p.page_no=w.number
                """);
    }

    static void update(Connection db, long folder, String sql) throws SQLException {
        try (var query = db.prepareStatement(sql)) {
            query.setLong(1, folder);
            query.executeUpdate();
        }
    }
}
