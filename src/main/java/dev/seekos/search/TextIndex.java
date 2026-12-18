package dev.seekos.search;

import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;

/** An in-memory inverted index. Each term points to files and their first matching lines. */
public final class TextIndex {
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{M}\\p{N}_]+");
    private final Map<String, Map<Path, Integer>> postings = new HashMap<>();

    public record Hit(Path file, int line) {}

    private static Set<String> tokens(String text) {
        Set<String> terms = new LinkedHashSet<>();
        var matcher = WORD.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) terms.add(matcher.group());
        return terms;
    }

    public void add(Path file, List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            for (String term : tokens(lines.get(i))) {
                postings.computeIfAbsent(term, key -> new HashMap<>()).putIfAbsent(file, i + 1);
            }
        }
    }

    /** All distinct terms must occur in the file, possibly on different lines. */
    public List<Hit> search(String query) {
        var terms = tokens(query);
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
