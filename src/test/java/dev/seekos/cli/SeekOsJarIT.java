package dev.seekos.cli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.*;

class SeekOsJarIT {
    @TempDir Path temp;
    private final Path jar = Path.of("target", "seekos.jar").toAbsolutePath();

    /** A clean working directory and only the packaged JAR on the child JVM's classpath. */
    private String launch(int exit, String... args) throws Exception {
        String launcher = System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java";
        Path java = Path.of(System.getProperty("java.home"), "bin", launcher);
        var command = new ArrayList<>(List.of(java.toString(), "-jar", jar.toString()));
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

    @Test void packagesJdbcServicesAndDesktopNativeLibraries() throws Exception {
        try (var archive = new JarFile(jar.toFile())) {
            for (String resource : List.of("META-INF/services/java.sql.Driver", "org/sqlite/JDBC.class",
                    "org/sqlite/native/Mac/aarch64/libsqlitejdbc.dylib",
                    "org/sqlite/native/Mac/x86_64/libsqlitejdbc.dylib",
                    "org/sqlite/native/Windows/x86_64/sqlitejdbc.dll",
                    "org/sqlite/native/Linux/x86_64/libsqlitejdbc.so")) {
                assertNotNull(archive.getEntry(resource), resource);
            }
        }
    }

    @Test void separateProcessesSearchEvenAfterSourceMoves() throws Exception {
        Path root = Files.createDirectory(temp.resolve("Test folder"));
        Files.writeString(root.resolve("sample.md"), "intro\nBinary\nSEARCH");
        String db = "data folder/demo.sqlite";
        assertEquals("Indexed 1 files | Skipped 0 | Matches 1\nsample.md:2",
                launch(0, "Test folder", "binary search"));
        assertEquals("New 1 | Changed 0 | Skipped 0 | Unchanged 0 | Deleted 0 | folder-1",
                launch(0, "index", "Test folder", "--db", db));
        assertTrue(launch(0, "index", "Test folder", "--db", db).contains("Unchanged 1"));
        Files.move(root, temp.resolve("moved"));
        assertEquals("Matches 1\nsample.md:2", launch(0, "search", "binary SEARCH", "--db", db));
        assertEquals("Matches 0", launch(0, "search", "absent", "--db", db));
    }

    @Test void givesClearErrorsWithoutCreatingDatabaseOrLeakingPaths() throws Exception {
        String missing = "private-folder";
        assertTrue(launch(2, "index", "source", "--bad", "db").contains("Usage"));
        assertTrue(launch(2, "search", " ", "--db", "db").contains("Usage"));
        assertTrue(launch(1, "search", "query", "--db", "db").contains("Run index first"));
        assertFalse(launch(1, "index", missing, "--db", "db").contains(missing));
        assertFalse(Files.exists(temp.resolve("db")));
    }
}
