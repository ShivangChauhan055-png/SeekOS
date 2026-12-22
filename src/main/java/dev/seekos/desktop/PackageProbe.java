package dev.seekos.desktop;

import dev.seekos.search.SearchQuery;
import dev.seekos.storage.SqliteIndexStore;
import dev.seekos.storage.WorkspaceIndex;
import java.nio.file.Path;
import java.util.*;

/** Exercises bundled classes, resources and native SQLite without initializing a display. */
final class PackageProbe {
    private PackageProbe() {}

    static void verify(Path home) throws Exception {
        require(Runtime.version().feature() == 21, "Java runtime");
        for (String name : List.of("javafx.scene.control.ListView", "org.fxmisc.richtext.CodeArea",
                "java.awt.Desktop", "org.sqlite.JDBC", "org.apache.pdfbox.Loader", "com.github.javaparser.JavaParser")) {
            Class.forName(name, false, PackageProbe.class.getClassLoader());
        }
        for (String name : List.of("SeekOS.png", "SeekOS.svg", "seekos.css", "icons.properties",
                "fonts/inter/Inter_400Regular.ttf", "fonts/inter/Inter_700Bold.ttf", "fonts/dm-mono/DMMono_400Regular.ttf")) {
            try (var in = PackageProbe.class.getResourceAsStream("/desktop/" + name)) {
                require(in != null && in.read() >= 0, name);
            }
        }
        // Use the same real path as FolderScanner, even when a parent is an alias.
        Path profile = home.toRealPath();
        var roots = Demo.install(profile);
        Path database = profile.resolve("index.sqlite");
        var index = new WorkspaceIndex(database);
        index.register(roots);
        var writer = new SqliteIndexStore(database);
        for (Path root : roots) writer.refresh(root);
        int folders = index.initialize().size();
        long files = index.fileCount();
        require(folders == 3 && files == 9,
                "demo library (expected 3 folders and 9 files, got " + folders + " and " + files + ")");
        var query = SearchQuery.parse("binary search");
        var hits = index.search(query, true);
        var view = SearchView.filter(hits, SearchView.Scope.SEARCH, null, 0, SearchView.Sort.RELEVANCE,
                Set.of(), List.of(), query);
        require(Arrays.equals(view.counts(), new int[]{6, 3, 1, 2}), "demo counts");
        var first = view.hits().getFirst();
        require(first.name().equals("BinarySearch.java") && first.result().line() == 3, "Java ranking");
        var access = new FileAccess();
        access.authorize(roots);
        var preview = new PreviewLoader(access);
        require(preview.source(first).content().contains("BinarySearch"), "source preview");
        var pdf = hits.stream().filter(hit -> hit.name().equals("Algorithms.pdf")).findFirst().orElseThrow();
        require(pdf.result().page() == 2 && preview.page(pdf, 2, 480, query.words()).pixels().length > 0, "PDF preview");
        index.search(query, true);
        require(index.cache().stats().hits() == 1, "warm lookup");
        require(index.search("getOrDefault").size() == 3 && index.search("calls:getOrDefault").size() == 2
                && index.search("method:getOrDefault").size() == 1, "AST");
        require(index.search("deadlock type:pdf").getFirst().result().page() == 3, "page isolation");
    }

    private static void require(boolean valid, String check) {
        if (!valid) throw new IllegalStateException("Bundled application check failed for " + check);
    }
}
