package dev.seekos.cli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class RelevanceJarIT {
    @TempDir Path temp;
    private final Path jar = Path.of("target", "seekos.jar").toAbsolutePath();

    /** A clean working directory and only the packaged JAR on the child JVM's classpath. */
    private String launch(int exit, String... args) throws Exception {
        String launcher = System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java";
        Path java = Path.of(System.getProperty("java.home"), "bin", launcher);
        var command = new ArrayList<>(List.of(java.toString(),
                "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                "-jar", jar.toString()));
        command.addAll(List.of(args));
        Path output = temp.resolve("process.log");
        Process child = new ProcessBuilder(command).directory(temp.toFile()).redirectErrorStream(true)
                .redirectOutput(output.toFile()).start();
        try {
            assertTrue(child.waitFor(30, TimeUnit.SECONDS), "Timed out waiting for SeekOS");
            String text = Files.readString(output).replace("\r\n", "\n").strip();
            assertEquals(exit, child.exitValue(), text);
            return text;
        } finally {
            if (child.isAlive()) child.destroyForcibly();
        }
    }

    @Test void relevanceIsOptInAndNeverAddsFilenameOnlyHits() throws Exception {
        var root = Files.createDirectory(temp.resolve("notes"));
        Files.writeString(root.resolve("A.txt"), "binary search");
        Files.writeString(root.resolve("BinarySearch.md"), "title\nbinary search");
        Files.writeString(root.resolve("BinarySearch.txt"), "other");
        launch(0, "index", "notes", "--db", "index.sqlite");
        String normal = launch(0, "search", "binary search", "--db", "index.sqlite");
        String ranked = launch(0, "search", "binary search", "--sort", "relevance", "--db", "index.sqlite");
        assertEquals("Matches 2\nA.txt:1\nBinarySearch.md:2", normal);
        assertEquals("Matches 2\nBinarySearch.md:2\nA.txt:1", ranked);
        launch(2, "search", "binary search", "--db", "index.sqlite", "--sort", "bad");
        launch(2, "index", "notes", "--db", "index.sqlite", "--sort", "relevance");
    }
}
