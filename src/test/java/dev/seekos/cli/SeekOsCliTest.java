package dev.seekos.cli;

import java.io.*;
import java.nio.file.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class SeekOsCliTest {
    @TempDir Path root;
    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    private final PrintStream stream = new PrintStream(bytes);

    @Test void reportsLineNumber() throws IOException {
        Files.writeString(root.resolve("test.txt"), "Intro\nBinary Search");
        assertEquals(0, SeekOsCli.run(new String[]{root.toString(), "binary search"}, stream, stream));
        assertTrue(bytes.toString().contains("test.txt:2"));
    }

    @Test void refusesEmptyArgumentsAndMissingFolder() {
        assertEquals(2, SeekOsCli.run(new String[]{}, stream, stream));
        assertEquals(2, SeekOsCli.run(new String[]{"", "match"}, stream, stream));
        assertEquals(1, SeekOsCli.run(new String[]{root.resolve("missing").toString(), "a"}, stream, stream));
    }
}
