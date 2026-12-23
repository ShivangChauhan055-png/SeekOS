package dev.seekos.storage;

import dev.seekos.search.SearchQuery;
import dev.seekos.search.SearchResult;

import java.io.IOException;
import java.nio.file.*;
import java.sql.*;
import java.util.*;

/** Desktop catalog operations. Writers run only while the indexing service has stopped. */
public final class WorkspaceIndex {
    private final Path database;
    private final ResultCache cache = new ResultCache(128, 12_000);

    public ResultCache cache() { return cache; }

    public WorkspaceIndex(Path database) { this.database = database.toAbsolutePath().normalize(); }

    public record Hit(Path root, Path relative, SearchResult result, boolean singleFile) {
        public Hit(Path root, Path relative, SearchResult result) {
            this(root, relative, result, false);
        }

        public Hit {
            if ((singleFile && !relative.equals(root.getFileName())) || !root.isAbsolute() ||
                    relative.isAbsolute() || relative.getRoot() != null ||
                    !relative.normalize().equals(relative) || relative.startsWith("..") ||
                    relative.toString().isBlank()) throw new IllegalArgumentException("Invalid indexed path.");
        }

        public Path path() { return singleFile ? root : root.resolve(relative); }
        public String name() { return relative.getFileName().toString(); }
        public String parent() {
            Path directory = singleFile ? root.getParent() : root;
            Path folder = directory.getFileName();
            String base = folder == null ? directory.toString() : folder.toString();
            return relative.getParent() == null ? base : base + " / " +
                    relative.getParent().toString().replace(relative.getFileSystem().getSeparator(), " / ");
        }
    }

    private interface Action<T> { T run(Connection db) throws SQLException, IOException; }

    private <T> T transaction(boolean write, Action<T> action) throws IOException {
        if (write) Files.createDirectories(database.getParent());
        if (Files.isSymbolicLink(database)) throw new IOException("Choose a local index file.");
        String url = "jdbc:sqlite:" + database.toUri().toASCIIString() + (write ? "" : "?mode=ro");
        try (var db = DriverManager.getConnection(url); var sql = db.createStatement()) {
            sql.execute("PRAGMA foreign_keys=ON");
            sql.execute("PRAGMA busy_timeout=2500");
            db.setAutoCommit(false);
            try {
                IndexSchema.check(db, write);
                T result = action.run(db);
                boolean changed = write && scalar(db, "SELECT total_changes()") > 0;
                Path canonical = changed ? database.toRealPath() : null;
                db.commit();
                if (changed) ResultCache.committed(canonical);
                return result;
            } catch (SQLException | IOException | RuntimeException e) {
                db.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IOException("Cannot access the local index. Check permissions and other writers.", e);
        }
    }

    private long scalar(Connection db, String sql) throws SQLException {
        try (var statement = db.createStatement(); var row = statement.executeQuery(sql)) {
            if (!row.next()) throw new SQLException("Missing SQLite response.");
            return row.getLong(1);
        }
    }

    public long fileCount() throws IOException {
        return transaction(false, db -> scalar(db, "SELECT count(*) FROM files"));
    }

    private Map<String, Path> roots(Connection db) throws SQLException {
        var roots = new LinkedHashMap<String, Path>();
        try (var sql = db.prepareStatement("SELECT id, path FROM folders ORDER BY id");
             var rs = sql.executeQuery()) {
            while (rs.next()) roots.put("folder-" + rs.getLong(1), Path.of(rs.getString(2)));
        }
        return roots;
    }

    public List<Path> initialize() throws IOException {
        return transaction(true, db -> List.copyOf(roots(db).values()));
    }

    // A direct source owns one catalog ID, even when several files share a parent.
    // Persist the kind separately so a missing file can never turn into a recursive scan.
    private Set<Path> singleFiles(Connection db) throws SQLException {
        if (scalar(db, "SELECT count(*) FROM sqlite_schema WHERE type='table' AND name='file_sources'") == 0)
            return Set.of();
        var paths = new HashSet<Path>();
        try (var sql = db.createStatement();
             var rows = sql.executeQuery("SELECT path FROM folders JOIN file_sources ON folders.id=file_sources.folder_id")) {
            while (rows.next()) paths.add(Path.of(rows.getString(1)));
        }
        return Set.copyOf(paths);
    }

    public Set<Path> singleFiles() throws IOException { return transaction(false, this::singleFiles); }

    public void register(List<Path> folders) throws IOException { register(folders, false); }

    public void registerFiles(List<Path> paths) throws IOException { register(paths, true); }

    private void register(List<Path> folders, boolean single) throws IOException {
        transaction(true, db -> {
            var current = new ArrayList<>(roots(db).values());
            try (var schema = db.createStatement()) {
                schema.executeUpdate("CREATE TABLE IF NOT EXISTS file_sources (" +
                        "folder_id INTEGER PRIMARY KEY REFERENCES folders(id) ON DELETE CASCADE)");
            }
            try (var sql = db.prepareStatement("INSERT INTO folders(path) VALUES(?)");
                 var mark = db.prepareStatement("INSERT INTO file_sources(folder_id) VALUES(last_insert_rowid())")) {
                for (var folder : folders) {
                    if (current.stream().anyMatch(p -> p.startsWith(folder) || folder.startsWith(p))) {
                        throw new IOException("Choose a folder outside the existing folders.");
                    }
                    sql.setString(1, folder.toString());
                    sql.executeUpdate();
                    if (single) mark.executeUpdate();
                    current.add(folder);
                }
            }
            return null;
        });
    }

    public void remove(Path folder) throws IOException {
        transaction(true, db -> {
            try (var sql = db.prepareStatement("DELETE FROM folders WHERE path=?")) {
                sql.setString(1, folder.toString());
                sql.executeUpdate();
            }
            try (var prune = db.prepareStatement("""
                    DELETE FROM terms WHERE NOT EXISTS (SELECT 1 FROM postings WHERE term_id=terms.id)
                    AND NOT EXISTS (SELECT 1 FROM page_postings WHERE term_id=terms.id)
                    """)) { prune.executeUpdate(); }
            return null;
        });
    }

    /** Check saved identities against committed rows, even when a drive is offline. */
    public Set<Path> missing(Set<Path> identities) throws IOException {
        return transaction(false, db -> {
            var missing = new HashSet<>(identities);
            var folders = roots(db).values();
            var direct = singleFiles(db);
            try (var check = db.prepareStatement("""
                    SELECT 1 FROM files f JOIN folders d ON f.folder_id=d.id
                    WHERE d.path=? AND f.relative_path=?
                    """)) {
                for (Path path : identities) {
                    for (Path root : folders) {
                        boolean file = direct.contains(root);
                        if (file ? !path.equals(root) : !path.startsWith(root)) continue;
                        check.setString(1, root.toString());
                        check.setString(2, (file ? path.getFileName() : root.relativize(path)).toString());
                        try (var rows = check.executeQuery()) {
                            if (rows.next()) missing.remove(path);
                        }
                    }
                }
            }
            return Set.copyOf(missing);
        });
    }

    public List<Hit> search(String text) throws IOException {
        var query = SearchQuery.parse(text);
        if (!text.isBlank() && query.words().isEmpty() && query.filters().isEmpty() && query.type() == null) {
            return List.of();
        }
        return search(query, true);
    }

    public List<Hit> search(SearchQuery query, boolean useCache) throws IOException {
        boolean catalog = query.words().isEmpty() && query.filters().isEmpty() && query.type() == null;
        if (!useCache || catalog) return read(query, catalog);
        cache.subscribe(database);
        return cache.get(query, () -> read(query, false));
    }

    /** Resolve the virtual folder labels in the same transaction as the hit list. */
    private List<Hit> read(SearchQuery query, boolean catalog) throws IOException {
        return transaction(false, db -> {
            var roots = roots(db);
            if (roots.isEmpty()) return List.of();
            var direct = singleFiles(db);
            var engine = new IndexedSearch(db, 2);
            var results = new ArrayList<SearchResult>();
            if (catalog) {
                for (String type : List.of("java", "pdf", "txt", "md")) {
                    results.addAll(engine.find(SearchQuery.parse("type:" + type)));
                }
                results.sort(Comparator.comparing(h -> h.file().toString()));
            } else results.addAll(engine.find(query));
            var hits = new ArrayList<Hit>();
            for (var result : results) {
                var path = result.file();
                var root = roots.values().iterator().next();
                if (roots.size() > 1) {
                    root = roots.get(path.getName(0).toString());
                    if (root == null || path.getNameCount() < 2) throw new IOException("Invalid folder identity.");
                    path = path.subpath(1, path.getNameCount());
                }
                hits.add(new Hit(root, path, result, direct.contains(root)));
            }
            return List.copyOf(hits);
        });
    }
}
