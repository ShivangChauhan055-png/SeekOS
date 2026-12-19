package dev.seekos.cli;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

class WatchJarIT {
    @TempDir Path temp;
    private final boolean windows = System.getProperty("os.name").startsWith("Windows");

    private Process launch(String output, String... args) throws Exception {
        Path java = Path.of(System.getProperty("java.home"), "bin", windows ? "java.exe" : "java");
        var command = new ArrayList<>(List.of(java.toString(), "-jar",
                Path.of("target", "seekos.jar").toAbsolutePath().toString()));
        command.addAll(List.of(args));
        return new ProcessBuilder(command).directory(temp.toFile()).redirectErrorStream(true)
                .redirectOutput(temp.resolve(output).toFile()).start();
    }

    private void awaitLog(Process watcher, String marker) throws Exception {
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(18);
        while (watcher.isAlive() && System.nanoTime() < limit) {
            if (Files.readString(temp.resolve("watch.log")).contains(marker)) return;
            TimeUnit.MILLISECONDS.sleep(50);
        }
        fail(Files.readString(temp.resolve("watch.log")));
    }

    @Test @Timeout(65) void independentSearchProcessAndTermination() throws Exception {
        var root = Files.createDirectory(temp.resolve("notes"));
        String db = "notes/live.sqlite";
        var watcher = launch("watch.log", "watch", "notes", "--db", db, "--threads", "2",
                "--queue-size", "1", "--debounce-ms", "60", "--reconcile-seconds", "5");
        try {
            awaitLog(watcher, "WATCHING");
            Files.writeString(root.resolve("Graph.java"), "PriorityQueue");
            awaitLog(watcher, "new=1");
            Process search = launch("query.log", "search", "PriorityQueue", "--db", db);
            assertTrue(search.waitFor(10, TimeUnit.SECONDS));
            assertEquals(0, search.exitValue());
            assertTrue(Files.readString(temp.resolve("query.log")).contains("Graph.java:1"));
        } finally {
            watcher.destroy();
            if (!watcher.waitFor(9, TimeUnit.SECONDS)) {
                watcher.destroyForcibly();
                fail("Shutdown timeout");
            }
        }
        if (!windows) assertTrue(Files.readString(temp.resolve("watch.log")).contains("STOPPED"));
        Process reopen = launch("restart.log", "search", "PriorityQueue", "--db", db);
        assertTrue(reopen.waitFor(10, TimeUnit.SECONDS));
        assertEquals(0, reopen.exitValue());
        assertTrue(Files.readString(temp.resolve("restart.log")).contains("Graph.java:1"));
    }
}
