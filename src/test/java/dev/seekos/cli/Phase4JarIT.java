package dev.seekos.cli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class Phase4JarIT {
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

    @Test void shadedParsersPersistAcrossProcesses() throws Exception {
        Path root = Files.createDirectory(temp.resolve("input"));
        for (String name : List.of("CS-Notes.pdf", "Student.java", "NotesOnly.java")) {
            Files.copy(Path.of("demo", name), root.resolve(name));
        }
        String db = "demo.sqlite";
        assertTrue(launch(0, "index", "input", "--db", db).contains("New 3"));
        Files.move(root, temp.resolve("offline"));
        assertEquals("Matches 1\nStudent.java:6 | uses:HashMap@6 | calls:getOrDefault@14",
                launch(0, "search", "uses:HashMap calls:getOrDefault", "--db", db));
        var output = launch(0, "search", "deadlock type:pdf", "--db", db);
        assertTrue(output.contains("Matches 2") && output.contains("Page: 1") && output.contains("Page: 4"));
        assertTrue(output.contains("Deadlock occurs"));
        assertEquals("Matches 0", launch(0, "search", "deadlock binary type:pdf", "--db", db));
    }

    @Test void invalidFiltersAreUsageErrors() throws Exception {
        assertTrue(launch(2, "search", "uses:", "--db", "index.sqlite").contains("Missing value"));
        assertTrue(launch(2, "search", "type:pdf class:App", "--db", "index.sqlite")
                .contains("Java filters require"));
        assertTrue(launch(0, "--help").contains("uses:HashMap"));
    }
}
