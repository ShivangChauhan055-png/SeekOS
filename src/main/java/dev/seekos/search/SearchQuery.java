package dev.seekos.search;

import java.util.*;
import java.util.regex.Pattern;

/** Whitespace separates operands. A colon introduces a filter. All operands are required. */
public record SearchQuery(Set<String> words, String type, List<Filter> filters) {
    public record Filter(String category, String name) {}

    private static final Set<String> TYPES = Set.of("java", "pdf", "txt", "md");
    private static final Set<String> CATEGORIES = Set.of("class", "interface", "record", "enum", "constructor",
            "method", "calls", "new", "uses", "imports", "variable");
    private static final String IDENTIFIER = "[\\p{javaJavaIdentifierStart}][\\p{javaJavaIdentifierPart}]*";
    private static final Pattern NAME = Pattern.compile(IDENTIFIER);
    private static final Pattern IMPORT = Pattern.compile(IDENTIFIER + "(?:\\." + IDENTIFIER + ")*+(?:\\.\\*)?");

    public static SearchQuery parse(String input) {
        String type = null;
        var filters = new LinkedHashSet<Filter>();
        var words = new LinkedHashSet<String>();
        for (String item : input.strip().split("(?U)\\s+")) {
            int colon = item.indexOf(':');
            if (colon < 0) {
                words.addAll(Tokenizer.tokens(item));
                continue;
            }
            String key = item.substring(0, colon).toLowerCase(Locale.ROOT);
            String value = item.substring(colon + 1);
            if (value.isEmpty()) throw new IllegalArgumentException("Missing value after filter colon.");
            if (key.equals("type")) {
                value = value.toLowerCase(Locale.ROOT);
                if (!TYPES.contains(value)) throw new IllegalArgumentException("Choose type:java, pdf, txt or md.");
                if (type != null && !type.equals(value)) throw new IllegalArgumentException("Conflicting type filters.");
                type = value;
            } else {
                if (!CATEGORIES.contains(key)) throw new IllegalArgumentException("Unknown search filter. See --help.");
                if (!(key.equals("imports") ? IMPORT : NAME).matcher(value).matches()) {
                    throw new IllegalArgumentException("Invalid Java filter value. Use an exact identifier or import.");
                }
                filters.add(new Filter(key, value));
            }
        }
        if (!filters.isEmpty() && type != null && !type.equals("java")) {
            throw new IllegalArgumentException("Java filters require type:java or no type filter.");
        }
        return new SearchQuery(Collections.unmodifiableSet(words), type, List.copyOf(filters));
    }
}
