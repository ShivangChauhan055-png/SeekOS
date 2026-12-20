package dev.seekos.storage;

import dev.seekos.extract.DocumentData;
import dev.seekos.extract.DocumentData.Symbol;
import dev.seekos.search.*;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.*;
import java.util.*;

/** Reads only the requested posting lists. Java performs the intersection and stable ordering. */
final class IndexedSearch {
    private record Location(Path path, long pageId, int page) {}
    private final Connection db;
    private final int schema;
    private final boolean multipleRoots;

    IndexedSearch(Connection db, int schema) throws SQLException {
        this.db = db;
        this.schema = schema;
        try (var query = db.prepareStatement("SELECT 1 FROM folders LIMIT 1 OFFSET 1");
             var rows = query.executeQuery()) {
            multipleRoots = rows.next();
        }
    }

    List<SearchResult> find(SearchQuery query) throws SQLException, IOException {
        if (schema == 1 && (!query.filters().isEmpty() || query.type() != null)) {
            throw new IOException("Phase 3 database. Run index or watch on each root to upgrade.");
        }
        var lists = new ArrayList<Map<Location, Integer>>();
        for (var filter : query.filters()) {
            var symbols = symbols(filter);
            if (symbols.isEmpty()) return List.of();
            lists.add(symbols);
        }
        for (String word : query.words()) {
            var locations = keyword(word, query.type(), !query.filters().isEmpty());
            if (locations.isEmpty()) return List.of();
            lists.add(locations);
        }
        if (lists.isEmpty() && query.type() != null) lists.add(files(query.type()));
        List<SearchResult> hits = new ArrayList<>();
        for (Location location : TextIndex.commonKeys(lists)) {
            var matches = new ArrayList<Symbol>();
            int first = Integer.MAX_VALUE;
            for (int i = 0; i < query.filters().size(); i++) {
                var filter = query.filters().get(i);
                int line = lists.get(i).get(location);
                matches.add(new Symbol(filter.category(), filter.name(), line));
                first = Math.min(first, line);
            }
            if (matches.isEmpty() && !query.words().isEmpty() && location.page() == 0) {
                for (var list : lists) first = Math.min(first, list.get(location));
            }
            Integer page = location.page() > 0 ? location.page() : null;
            Integer line = first < Integer.MAX_VALUE ? first : null;
            String preview = page == null ? "" : preview(location.pageId(), query.words());
            hits.add(new SearchResult(location.path(), DocumentData.type(location.path().toString()),
                    line, page, matches, preview));
        }
        hits.sort(Comparator.comparing((SearchResult hit) -> hit.file().toString())
                .thenComparingInt(hit -> hit.page() == null ? 0 : hit.page()));
        return List.copyOf(hits);
    }

    private Map<Location, Integer> files(String type) throws SQLException {
        var hits = new HashMap<Location, Integer>();
        try (var sql = db.prepareStatement("SELECT folder_id, relative_path, 0, 0, 0 FROM files WHERE file_type=?")) {
            sql.setString(1, type);
            collect(sql, hits);
        }
        return hits;
    }

    private Map<Location, Integer> symbols(SearchQuery.Filter filter) throws SQLException {
        var hits = new HashMap<Location, Integer>();
        try (var sql = db.prepareStatement("""
                SELECT f.folder_id, f.relative_path, 0, 0, min(s.line)
                FROM java_symbols s JOIN files f ON f.id=s.file_id
                WHERE s.category=? AND s.name=? GROUP BY s.file_id
                """)) {
            sql.setString(1, filter.category());
            sql.setString(2, filter.name());
            collect(sql, hits);
        }
        return hits;
    }

    private Map<Location, Integer> keyword(String word, String type, boolean javaOnly) throws SQLException {
        var hits = new HashMap<Location, Integer>();
        if (!"pdf".equals(type)) {
            String selected = javaOnly ? "java" : type;
            String query = """
                    SELECT f.folder_id, f.relative_path, 0, 0, p.first_line
                    FROM terms t JOIN postings p ON p.term_id=t.id JOIN files f ON f.id=p.file_id
                    WHERE t.word=?
                    """ + (selected == null ? "" : " AND f.file_type=?");
            try (var sql = db.prepareStatement(query)) {
                sql.setString(1, word);
                if (selected != null) sql.setString(2, selected);
                collect(sql, hits);
            }
        }
        if (schema >= 2 && !javaOnly && (type == null || type.equals("pdf"))) {
            try (var sql = db.prepareStatement("""
                    SELECT f.folder_id, f.relative_path, p.id, p.page_no, 0
                    FROM terms t JOIN page_postings x ON x.term_id=t.id
                    JOIN pdf_pages p ON p.id=x.page_id JOIN files f ON f.id=p.file_id
                    WHERE t.word=?
                    """)) {
                sql.setString(1, word);
                collect(sql, hits);
            }
        }
        return hits;
    }

    private void collect(PreparedStatement sql, Map<Location, Integer> hits) throws SQLException {
        try (var rows = sql.executeQuery()) {
            while (rows.next()) {
                Path file = Path.of(rows.getString(2));
                if (multipleRoots) file = Path.of("folder-" + rows.getLong(1)).resolve(file);
                hits.put(new Location(file, rows.getLong(3), rows.getInt(4)), rows.getInt(5));
            }
        }
    }

    private String preview(long page, Set<String> words) throws SQLException {
        try (var sql = db.prepareStatement("SELECT body FROM pdf_pages WHERE id=?")) {
            sql.setLong(1, page);
            try (var row = sql.executeQuery()) {
                if (!row.next()) throw new SQLException("Missing page.");
                return Tokenizer.snippet(row.getString(1), words);
            }
        }
    }
}
