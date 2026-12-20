package dev.seekos.search;

import dev.seekos.extract.DocumentData.Symbol;
import java.nio.file.Path;
import java.util.List;

/** One matching source file or PDF page. A type-only hit has no artificial line or page. */
public record SearchResult(Path file, String type, Integer line, Integer page,
                           List<Symbol> symbols, String preview) {
    public SearchResult {
        symbols = List.copyOf(symbols);
    }

    public String fileName() { return file.getFileName().toString(); }
}
