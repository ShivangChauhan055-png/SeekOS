package dev.seekos.search;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** The same whole-word rules apply to documents and queries in both modes. */
public final class Tokenizer {
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{M}\\p{N}_]+");

    private Tokenizer() {}

    public static Set<String> tokens(String text) {
        Set<String> terms = new LinkedHashSet<>();
        var matcher = WORD.matcher(text.toLowerCase(Locale.ROOT));
        while (matcher.find()) terms.add(matcher.group());
        return terms;
    }

    public static Map<String, Integer> firstLines(List<String> lines) {
        Map<String, Integer> first = new HashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            for (String term : tokens(lines.get(i))) first.putIfAbsent(term, i + 1);
        }
        return first;
    }
}
