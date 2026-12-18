package dev.seekos.search;

import java.nio.file.Path;
import java.util.*;

/** An in-memory inverted index. Each term points to files and their first matching lines. */
public final class TextIndex {
    private final Map<String, Map<Path, Integer>> postings = new HashMap<>();

    public record Hit(Path file, int line) {}

    public void add(Path file, List<String> lines) {
        Tokenizer.firstLines(lines).forEach((term, line) -> addPosting(term, file, line));
    }

    public void addPosting(String term, Path file, int line) {
        postings.computeIfAbsent(term, key -> new HashMap<>()).putIfAbsent(file, line);
    }

    /** All distinct terms must occur in the file, possibly on different lines. */
    public List<Hit> search(String query) {
        return searchTerms(Tokenizer.tokens(query));
    }

    public List<Hit> searchTerms(Set<String> terms) {
        if (terms.isEmpty()) return List.of();

        var lists = new ArrayList<Map<Path, Integer>>();
        for (String term : terms) {
            var files = postings.get(term);
            if (files == null) return List.of();
            lists.add(files);
        }
        var smallest = Collections.min(lists, Comparator.comparingInt(Map::size));
        List<Hit> hits = new ArrayList<>();
        for (Path path : smallest.keySet()) {
            int line = Integer.MAX_VALUE;
            for (var files : lists) {
                Integer position = files.get(path);
                if (position == null) {
                    line = Integer.MAX_VALUE;
                    break;
                }
                line = Math.min(line, position);
            }
            if (line != Integer.MAX_VALUE) hits.add(new Hit(path, line));
        }
        hits.sort(Comparator.comparing(hit -> hit.file().toString()));
        return List.copyOf(hits);
    }
}
