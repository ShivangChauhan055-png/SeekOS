package dev.seekos.desktop;

import dev.seekos.storage.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class DesktopPreviewTest {
    @TempDir Path home;
    WorkspaceIndex index;
    PreviewLoader loader;

    @BeforeEach void indexDemo() throws Exception {
        var roots = Demo.install(home.toRealPath());
        var db = home.resolve("demo.sqlite");
        index = new WorkspaceIndex(db);
        index.register(roots);
        var access = new FileAccess();
        access.authorize(roots);
        loader = new PreviewLoader(access);
        for (Path root : roots) new SqliteIndexStore(db).refresh(root);
    }

    @Test void demoUsesRealDocumentsAndExistingSearchSemantics() throws Exception {
        var hits = index.search("binary search");
        var model = SearchView.filter(hits, SearchView.Scope.SEARCH, null, 0,
                SearchView.Sort.DEFAULT, Set.of(), List.of());
        assertArrayEquals(new int[]{6, 3, 1, 2}, model.counts());
        assertEquals("BinarySearch.java", hits.getFirst().name());
        assertTrue(loader.snippet(hits.getFirst()).contains("Binary search"));
        assertEquals(3, index.search("deadlock type:pdf").getFirst().result().page());
        assertTrue(index.search("deadlock binary type:pdf").isEmpty());
    }

    @Test void structuredHighlightUsesMatchedLineAndPreservesIndentation() throws Exception {
        var hit = index.search("calls:getOrDefault").stream().filter(h -> h.name().equals("Student.java")).findFirst().orElseThrow();
        var source = loader.source(hit);
        var styled = Highlight.style(source, 0, SearchView.validate("calls:getOrDefault"), hit);
        assertEquals(source.content(), styled.text());
        assertTrue(styled.text().contains("        return scores.getOrDefault"));
        assertEquals(styled.text().length(), styled.spans().length());
        assertTrue(styled.spans().stream().anyMatch(span -> span.getStyle().contains("match")));
        assertFalse(Highlight.matches("getOrDefault", SearchView.validate("calls:getOrDefault"), hit, 1));
    }

    @Test void selectedPageIsRasterizedWithTextMarksAndBoundedZoom() throws Exception {
        var h = index.search("binary search type:pdf").getFirst();
        var p = loader.page(h, h.result().page(), 600, Set.of("binary", "search"));
        assertEquals(2, p.number());
        assertEquals(3, p.total());
        assertTrue(p.text().contains("Binary search"));
        assertFalse(p.marks().isEmpty());
        assertTrue(Arrays.stream(p.pixels()).distinct().limit(3).count() >= 3);
        var zoomed = loader.page(h, 1, 100_000, Set.of());
        assertTrue(zoomed.width() > p.width());
        assertTrue(zoomed.pixels().length <= 6_000_000);
        assertTrue(zoomed.marks().isEmpty());
    }

    @Test void unavailablePageChangedAndDeletedDocumentsAreRecoverable() throws Exception {
        var hit = index.search("type:pdf").getFirst();
        assertThrows(IOException.class, () -> loader.page(hit, 4, 600, Set.of()));
        Files.writeString(hit.path(), "damaged");
        assertThrows(IOException.class, () -> loader.page(hit, 1, 600, Set.of()));
        Files.delete(hit.path());
        assertThrows(IOException.class, () -> loader.page(hit, 1, 600, Set.of()));
    }

    @Test void boundedSectionCoversDistantMatchingLine() throws Exception {
        var hit = index.search("type:md").getFirst();
        var input = new PreviewLoader.Source("# Title\n" + "line\n".repeat(24000) + "keyword", 24002);
        var part = Highlight.style(input, Highlight.offset(input, 24002), SearchView.validate("keyword"), hit);
        assertTrue(part.first() > 1 && part.text().length() <= 80000);
        assertTrue(part.text().endsWith("keyword"));
        assertEquals(24002, part.last());
    }
}
