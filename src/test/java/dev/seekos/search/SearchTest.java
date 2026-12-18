package dev.seekos.search;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class SearchTest {
    @TempDir Path root;

    @Test void combinesDifferentLinesAndKeepsFirstLocation() {
        var index = new TextIndex();
        var file = Path.of("A.txt");
        index.add(file, List.of("intro", "Binary", "Search", "search again"));
        index.add(Path.of("B.txt"), List.of("Binary semaphore"));
        assertEquals(List.of(new TextIndex.Hit(file, 2)), index.search("SEARCH, binary search"));
    }

    @Test void wholeWordsOnlyAndNoAccidentalMatchAll() {
        var index = new TextIndex();
        index.add(Path.of("a.java"), List.of("HashMap"));
        for (String query : List.of("", "!!", "Hash", "missing HashMap"))
            assertTrue(index.search(query).isEmpty());
    }

    @Test void foldersWithSpacesUnicodeAndStableOrdering() throws IOException {
        var folder = Files.createDirectory(root.resolve("My Notes"));
        Files.writeString(folder.resolve("b.MD"), "नमस्ते");
        Files.writeString(folder.resolve("a.TXT"), "नमस्ते");
        var result = new FolderScanner().scan(root);
        assertEquals(2, result.indexed());
        assertEquals(List.of("a.TXT", "b.MD"), result.index().search("नमस्ते").stream()
            .map(hit -> hit.file().getFileName().toString()).toList());
    }

    @Test void ignoresDotFilesBuildOutputsAndUnsupportedExtensions() throws IOException {
        for (String dir : List.of("build", ".git", "target", "node_modules", "out"))
            Files.writeString(Files.createDirectory(root.resolve(dir)).resolve("test.txt"), "secret");
        Files.writeString(root.resolve(".hidden.txt"), "secret");
        Files.writeString(root.resolve("doc.pdf"), "secret");
        Files.writeString(root.resolve("Code.java"), "System.out.println();");
        var result = new FolderScanner().scan(root);
        assertEquals(1, result.indexed());
        assertTrue(result.index().search("secret").isEmpty());
        assertEquals(1, result.index().search("println").size());
    }

    @Test void isolatesOversizedAndInvalidUtf8Files() throws IOException {
        Files.write(root.resolve("big.txt"), new byte[2 * 1024 * 1024 + 1]);
        Files.write(root.resolve("bad.txt"), new byte[]{(byte) 0xff});
        Files.writeString(root.resolve("good.txt"), "ok");
        var result = new FolderScanner().scan(root);
        assertEquals(2, result.skipped());
        assertEquals(1, result.indexed());
    }

    @Test void rescanningReflectsDeletions() throws IOException {
        var file = Files.writeString(root.resolve("a.txt"), "old");
        var scanner = new FolderScanner();
        assertEquals(1, scanner.scan(root).indexed());
        Files.delete(file);
        assertTrue(scanner.scan(root).index().search("old").isEmpty());
    }
}
