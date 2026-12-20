package dev.seekos.extract;

import dev.seekos.extract.DocumentData.Symbol;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class JavaAnalyzerTest {
    @Test void declarationsAndJava21Syntax() {
        var doc = JavaAnalyzer.analyze("""
                interface Job {}
                enum Mode { RUN }
                record Point(int x) { Point {} }
                class App {
                    App() {}
                    int read(Object value) {
                        return switch (value) {
                            case Point(int x) -> x;
                            default -> 0;
                        };
                    }
                }
                """);
        assertEquals(DocumentData.State.OK, doc.state());
        assertTrue(doc.symbols().containsAll(Set.of(
                new Symbol("interface", "Job", 1), new Symbol("enum", "Mode", 2),
                new Symbol("record", "Point", 3), new Symbol("constructor", "Point", 3),
                new Symbol("class", "App", 4), new Symbol("constructor", "App", 5),
                new Symbol("method", "read", 6))), doc.toString());
    }

    @Test void onlySyntaxContributesSymbols() {
        var doc = JavaAnalyzer.analyze("""
                import java.util.HashMap;
                // new HashMap<>()
                class A {
                    String note = "map.getOrDefault(x, 0)";
                    int getOrDefault() { return 1; }
                }
                """);
        assertTrue(doc.symbols().contains(new Symbol("imports", "java.util.HashMap", 1)));
        assertTrue(doc.symbols().contains(new Symbol("method", "getOrDefault", 5)));
        assertFalse(doc.symbols().stream().anyMatch(s -> s.category().equals("calls")
                || (s.category().equals("uses") && s.name().equals("HashMap"))));
    }

    @Test void qualifiedTypesGenericsAndMultilineNames() {
        var doc = JavaAnalyzer.analyze("""
                import java.util.*;
                class App {
                    java.util.List<Point> items = new ArrayList<>();
                    void work() {
                        items
                            .clear();
                    }
                }
                """);
        assertTrue(doc.symbols().containsAll(Set.of(new Symbol("imports", "java.util.*", 1),
                new Symbol("uses", "List", 3), new Symbol("uses", "Point", 3),
                new Symbol("new", "ArrayList", 3), new Symbol("variable", "items", 3),
                new Symbol("calls", "clear", 6))));
        assertFalse(doc.symbols().stream().anyMatch(s -> s.name().equals("util")));
    }

    @Test void partialTreeNeverEscapes() {
        var doc = JavaAnalyzer.analyze("class Good {} class Broken { int value = ");
        assertEquals(DocumentData.State.JAVA_TEXT_ONLY, doc.state());
        assertTrue(doc.symbols().isEmpty());
    }
}
