package dev.seekos.desktop;

import dev.seekos.search.SearchQuery;
import dev.seekos.search.Relevance;
import dev.seekos.storage.WorkspaceIndex.Hit;
import java.nio.file.Path;
import java.util.*;

/** Derived presentation state. Matching and default ordering stay with the Phase 4 index. */
record SearchView(List<Hit> hits, int[] counts, int stars) {
    enum Scope { SEARCH, STARRED, RECENT }
    enum Sort {
        RELEVANCE("Relevance"), DEFAULT("Default"), NAME("File name"), TYPE("File type");
        final String label;
        Sort(String label) { this.label = label; }

        Sort effective(Scope scope, SearchQuery query) {
            return this == RELEVANCE && (scope != Scope.SEARCH || query.words().isEmpty()) ? DEFAULT : this;
        }
    }
    static SearchQuery validate(String text) {
        if (text.length() > 2048) throw new IllegalArgumentException("Use a shorter query.");
        var query = SearchQuery.parse(text);
        if (!text.isBlank() && query.type() == null && query.words().isEmpty() && query.filters().isEmpty()) {
            throw new IllegalArgumentException("Enter a word or a filter.");
        }
        return query;
    }

    static int category(Hit h) {
        return switch (h.result().type()) { case "java" -> 1; case "pdf" -> 2; default -> 3; };
    }

    static SearchView filter(List<Hit> data, Scope scope, Path folder, int tab, Sort sort,
                             Set<Path> stars, List<Path> recent) {
        return filter(data, scope, folder, tab, sort, stars, recent, SearchQuery.parse(""));
    }

    static SearchView filter(List<Hit> data, Scope scope, Path folder, int tab, Sort sort,
                             Set<Path> stars, List<Path> recent, SearchQuery query) {
        List<Hit> hits = new ArrayList<>();
        int[] counts = new int[4];
        for (var hit : data) {
            if (folder != null && !hit.root().equals(folder)) continue;
            if (scope == Scope.STARRED && !stars.contains(hit.path())) continue;
            if (scope == Scope.RECENT && !recent.contains(hit.path())) continue;
            counts[0]++;
            counts[category(hit)]++;
            if (tab == 0 || tab == category(hit)) hits.add(hit);
        }
        switch (sort.effective(scope, query)) {
            case RELEVANCE -> hits = new Relevance(query).rank(hits, Hit::result);
            case NAME -> hits.sort(Comparator.comparing(Hit::name, String.CASE_INSENSITIVE_ORDER));
            case TYPE -> hits.sort(Comparator.comparing(h -> h.result().type()));
            case DEFAULT -> {
                if (scope == Scope.RECENT) hits.sort(Comparator.comparingInt(h -> recent.indexOf(h.path())));
            }
        }
        return new SearchView(List.copyOf(hits), counts, stars.size());
    }

    int selected(Hit old) {
        if (hits.isEmpty()) return -1;
        if (old != null) {
            for (int i = 0; i < hits.size(); i++) {
                var next = hits.get(i);
                if (next.path().equals(old.path()) && Objects.equals(next.result().page(), old.result().page())) return i;
            }
        }
        return 0;
    }
}
