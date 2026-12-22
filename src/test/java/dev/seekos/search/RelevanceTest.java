package dev.seekos.search;

import dev.seekos.extract.DocumentData.Symbol;
import org.junit.jupiter.api.Test;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class RelevanceTest {
    private final Relevance ranker = new Relevance(SearchQuery.parse("binary search"));

    private SearchResult text(String file) {
        return new SearchResult(Path.of(file), "txt", 3, null, List.of(), "");
    }

    @Test void wholeStemBeatsTokensAndSubstringsCannotBoost() {
        for (String file : List.of("BinarySearch.java", "binary SEARCH.txt", "binary_search.md", "Binary-Search.pdf")) {
            assertEquals(100, ranker.score(text(file)));
        }
        assertEquals(30, ranker.score(text("MyBinarySearchNotes.md")));
        assertEquals(5, ranker.score(text("Search patterns.md")));
        assertEquals(0, ranker.score(text("research.txt")));
        assertEquals(0, ranker.score(text("binary/Notes.txt")));
    }

    @Test void unicodeCamelCaseAcronymsAndDecomposedSpelling() {
        assertEquals(100, new Relevance(SearchQuery.parse("CAFÉ हिंदी")).score(text("Cafe\u0301-हिंदी.md")));
        assertEquals(100, new Relevance(SearchQuery.parse("pdf reader")).score(text("PDFReader.java")));
    }

    @Test void existingStructuredEvidenceCanBreakATieWithoutChangingTheAnchor() {
        var hit = new SearchResult(Path.of("Notes.java"), "java", 21, null,
                List.of(new Symbol("method", "binarySearch", 21)), "");
        assertEquals(8, ranker.score(hit));
        var ordered = ranker.rank(List.of(text("A.txt"), hit), h -> h);
        assertSame(hit, ordered.getFirst());
        assertEquals(21, ordered.getFirst().line());
    }

    @Test void rootPathAndPageOrderIsIndependentOfInputOrder() {
        var second = text("folder-2/Notes.txt");
        var first = text("folder-1/Notes.txt");
        var p3 = new SearchResult(Path.of("folder-2/P.pdf"), "pdf", null, 3, List.of(), "");
        var p1 = new SearchResult(p3.file(), "pdf", null, 1, List.of(), "");
        var expected = List.of(first, second, p1, p3);
        assertEquals(expected, ranker.rank(expected.reversed(), h -> h));
        assertEquals(expected, ranker.rank(List.of(p3, second, first, p1), h -> h));
    }

    @Test void noKeywordsPreserveEngineOrder() {
        var hits = List.of(text("Z.txt"), text("A.txt"));
        for (var q : List.of("", "type:txt", "calls:add")) {
            assertEquals(hits, new Relevance(SearchQuery.parse(q)).rank(hits, h -> h));
        }
    }

    @Test void nearestRankUsesOnlyNewestSamplesAndSupportsReset() {
        var window = new LatencyWindow(20);
        assertEquals(0, window.snapshot().count());
        window.record(9_999);
        for (int i = 20; i > 0; i--) window.record(i);
        assertEquals(new LatencyWindow.Snapshot(20, 1, 10, 19), window.snapshot());
        window.reset();
        assertEquals(0, window.snapshot().count());
        window.record(25);
        assertEquals(new LatencyWindow.Snapshot(1, 25, 25, 25), window.snapshot());
    }
}
