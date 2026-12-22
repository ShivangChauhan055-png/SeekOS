package dev.seekos.search;

import java.io.File;
import java.text.Normalizer;
import java.util.*;
import java.util.function.Function;
import java.util.regex.Pattern;

/** Scores already eligible results. No document reads, SQL or changes to anchors. */
public final class Relevance {
    private static final Pattern CAMEL = Pattern.compile(
            "(?<=[\\p{Ll}\\p{N}])(?=\\p{Lu})|(?<=\\p{Lu})(?=\\p{Lu}\\p{Ll})");
    private static final Pattern SEPARATOR = Pattern.compile("(?U)[\\s_-]+");
    private static final Set<String> DECLARATIONS = Set.of("class", "interface", "enum", "record", "method", "constructor");
    private final List<String> words;

    public Relevance(SearchQuery query) {
        words = parts(String.join(" ", query.words()));
    }

    private static List<String> parts(String text) {
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFC);
        String separated = CAMEL.matcher(normalized).replaceAll(" ").toLowerCase(Locale.ROOT);
        return SEPARATOR.splitAsStream(separated).filter(s -> !s.isEmpty()).toList();
    }

    public int score(SearchResult hit) {
        if (words.isEmpty()) return 0;
        String file = hit.fileName();
        int dot = file.lastIndexOf('.');
        var name = parts(dot > 0 ? file.substring(0, dot) : file);
        int score = 0;
        if (name.equals(words)) score = 100;
        else if (name.containsAll(words)) score = 30;
        else if (words.stream().anyMatch(name::contains)) score = 5;

        for (var symbol : hit.symbols()) {
            if (DECLARATIONS.contains(symbol.category()) && parts(symbol.name()).equals(words)) return score + 8;
        }
        return score;
    }

    private record Ranked<T>(T value, int score, String path, String spelling, int page, int line) {}

    /** Decorate once per hit. The engine includes the persisted folder-N prefix for multi-root indices. */
    public <T> List<T> rank(List<T> hits, Function<T, SearchResult> result) {
        if (words.isEmpty() || hits.size() < 2) return List.copyOf(hits);
        var ranked = new ArrayList<Ranked<T>>(hits.size());
        for (T value : hits) {
            var hit = result.apply(value);
            String path = hit.file().normalize().toString().replace(File.separatorChar, '/');
            ranked.add(new Ranked<>(value, score(hit), Normalizer.normalize(path, Normalizer.Form.NFC),
                    path, Objects.requireNonNullElse(hit.page(), 0), Objects.requireNonNullElse(hit.line(), 0)));
        }
        ranked.sort(Comparator.comparingInt(Ranked<T>::score).reversed()
                .thenComparing(Ranked::path).thenComparing(Ranked::spelling)
                .thenComparingInt(Ranked::page).thenComparingInt(Ranked::line));
        return ranked.stream().map(Ranked::value).toList();
    }
}
