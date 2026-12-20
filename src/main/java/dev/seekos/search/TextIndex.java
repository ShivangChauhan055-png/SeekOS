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
        List<Hit> hits = new ArrayList<>();
        for (Path path : commonKeys(lists)) {
            int line = lists.stream().mapToInt(files -> files.get(path)).min().orElseThrow();
            hits.add(new Hit(path, line));
        }
        hits.sort(Comparator.comparing(hit -> hit.file().toString()));
        return List.copyOf(hits);
    }

    /** Works with file paths in memory and file/page identities in SQLite. */
    public static <K> List<K> commonKeys(List<Map<K, Integer>> lists) {
        if (lists.isEmpty()) return List.of();
        var smallest = Collections.min(lists, Comparator.comparingInt(Map::size));
        List<K> matches = new ArrayList<>();
        for (K key : smallest.keySet()) {
            if (lists.stream().allMatch(map -> map.containsKey(key))) matches.add(key);
        }
        return matches;
    }
}
