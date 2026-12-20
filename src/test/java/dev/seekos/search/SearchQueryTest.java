package dev.seekos.search;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SearchQueryTest {
    @Test void separatesKeywordsFromExactIdentifiers() {
        var q = SearchQuery.parse(" TYPE:Java  USeS:HashMap binary-SEARCH binary uses:HashMap method:पढ़ो ");
        assertEquals("java", q.type());
        assertEquals(Set.of("binary", "search"), q.words());
        assertEquals(List.of(new SearchQuery.Filter("uses", "HashMap"),
                new SearchQuery.Filter("method", "पढ़ो")), q.filters());
    }

    @Test void rejectsMissingInvalidAndContradictoryFilters() {
        for (String query : List.of("calls:", "typo:Java", "type:doc", "uses:3F", "uses:List<String>",
                "type:pdf method:test", "type:java type:md", "imports:java..util", "method:x'OR'1",
                "class:A:B", "uses:java.util.HashMap")) {
            var e = assertThrows(IllegalArgumentException.class, () -> SearchQuery.parse(query), query);
            assertFalse(e.getMessage().isBlank());
        }
    }

    @Test void deduplicatesMatchingTypesAndPreservesWildcardImports() {
        var q = SearchQuery.parse("type:JAVA type:java imports:java.util.*");
        assertEquals("java", q.type());
        assertEquals("java.util.*", q.filters().getFirst().name());
    }
}
