package dev.seekos.extract;

import java.util.List;
import java.util.Set;

/** Additional worker output. Ordinary file postings still follow the Phase 3 path. */
public record DocumentData(State state, Set<Symbol> symbols, List<Page> pages) {
    public enum State { OK, JAVA_TEXT_ONLY, NO_TEXT, INVALID_PDF, ENCRYPTED, LIMIT }
    public record Symbol(String category, String name, int line) {}
    public record Page(int number, String text, Set<String> words) {}

    public static DocumentData empty(State state) {
        return new DocumentData(state, Set.of(), List.of());
    }

    public static String type(String path) {
        return path.substring(path.lastIndexOf('.') + 1).toLowerCase(java.util.Locale.ROOT);
    }
}
