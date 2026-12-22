package dev.seekos.desktop;

import dev.seekos.search.SearchQuery;
import dev.seekos.storage.WorkspaceIndex.Hit;
import org.fxmisc.richtext.model.StyleSpans;
import org.fxmisc.richtext.model.StyleSpansBuilder;
import java.util.*;
import java.util.regex.*;

/** Presentation only. JavaParser and the posting lists determine which files match. */
final class Highlight {
    static final Pattern WORD = Pattern.compile("[\\p{L}\\p{M}\\p{N}_]+");
    private static final Pattern JAVA = Pattern.compile(
            "//[^\\n]*|/\\*[\\s\\S]*?(?:\\*/|\\z)|\"\"\"[\\s\\S]*?(?:\"\"\"|\\z)|"
            + "\"(?:\\\\.|[^\"\\\\\\n])*+\"?|'(?:\\\\.|[^'\\\\\\n])*+'?|"
            + "[\\p{javaJavaIdentifierStart}][\\p{javaJavaIdentifierPart}]*|[0-9][0-9a-fA-F_x.]*|[+*/%=!<>?&|^-]+");
    private static final Set<String> KEYWORDS = Set.of(("abstract assert boolean break byte case catch char class " +
            "const continue default do double else enum extends final finally float for goto if implements import " +
            "instanceof int interface long native new package private protected public return short static strictfp " +
            "super switch synchronized this throw throws transient try void volatile while record var yield sealed " +
            "permits true false null").split(" "));

    static boolean matches(String token, SearchQuery q, Hit hit, int line) {
        if (q.words().contains(token.toLowerCase(Locale.ROOT))) return true;
        return hit.result().symbols().stream().anyMatch(s -> s.line() == line &&
                (s.name().equals(token) || s.category().equals("imports") && s.name().endsWith("." + token)));
    }

    record Styled(String text, int offset, StyleSpans<Collection<String>> spans, int first, int last) {}

    static Styled style(PreviewLoader.Source source, int offset, SearchQuery query, Hit hit) {
        String all = source.content();
        int start = Math.clamp(offset, 0, all.length());
        int end = Math.min(all.length(), start + 80000);
        if (end < all.length()) {
            int boundary = all.lastIndexOf('\n', end - 1);
            if (boundary > start + 40000) end = boundary + 1;
            if (Character.isLowSurrogate(all.charAt(end))) end--;
        }
        String text = all.substring(start, end);
        int first = 1;
        for (int i = 0; i < start; i++) if (all.charAt(i) == '\n') first++;
        int line = first;
        var builder = new StyleSpansBuilder<Collection<String>>();
        boolean code = hit.result().type().equals("java");
        boolean markdown = hit.result().type().equals("md");
        boolean fence = false;
        var arguments = new HashSet<String>();
        if (code) {
            var parameters = Pattern.compile("(?:[(,])\\s*(?:final\\s+)?[\\w.<>\\[\\]]+\\s+(\\w+)\\s*(?=[,)])").matcher(text);
            while (parameters.find()) arguments.add(parameters.group(1));
        }
        var lex = JAVA.matcher(text);
        boolean next = code && lex.find();
        for (int pos = 0; pos < text.length(); line++) {
            int nl = text.indexOf('\n', pos);
            int stop = nl < 0 ? text.length() : nl + 1;
            String body = text.substring(pos, stop);
            String kind = "plain";
            if (markdown) {
                if (body.startsWith("```")) fence = !fence;
                if (fence || body.startsWith("```")) kind = "fenced";
                else if (body.startsWith("# ")) kind = "heading";
                else if (body.startsWith("##")) kind = "subheading";
            }
            while (pos < stop) {
                if (next && lex.end() <= pos) { next = lex.find(); continue; }
                boolean token = next && lex.start() <= pos;
                int limit = next ? Math.min(stop, token ? lex.end() : lex.start()) : stop;
                String syntax = token ? kind(lex.group(), text, lex.end(), arguments) : kind;
                var words = WORD.matcher(text).region(pos, limit);
                while (words.find()) {
                    if (!matches(words.group(), query, hit, line)) continue;
                    if (words.start() > pos) builder.add(List.of(syntax), words.start() - pos);
                    builder.add(List.of("match"), words.end() - words.start());
                    pos = words.end();
                }
                if (limit > pos) builder.add(List.of(syntax), limit - pos);
                pos = limit;
            }
        }
        return new Styled(text, start, text.isEmpty() ? null : builder.create(), first, line - 1);
    }

    static int offset(PreviewLoader.Source source, Integer line) {
        if (line == null || source.content().length() <= 80000) return 0;
        int index = 0;
        for (int i = 1; i < line; i++) {
            index = source.content().indexOf('\n', index) + 1;
            if (index == 0) break;
        }
        if (index < 60000) return 0;
        int cut = index - 32000;
        return Math.max(cut, source.content().lastIndexOf('\n', cut) + 1);
    }

    private static String kind(String token, String text, int end, Set<String> arguments) {
        if (token.startsWith("//") || token.startsWith("/*")) return "comment";
        char c = token.charAt(0);
        if (c == '"' || c == 39) return "string";
        if (KEYWORDS.contains(token)) return "keyword";
        if (Character.isDigit(c)) return "number";
        if (Character.isUpperCase(c)) return "type";
        if (!Character.isJavaIdentifierStart(c)) return "operator";
        if (arguments.contains(token)) return "argument";
        while (end < text.length() && Character.isWhitespace(text.charAt(end))) end++;
        return end < text.length() && text.charAt(end) == '(' ? "method" : "identifier";
    }
}
