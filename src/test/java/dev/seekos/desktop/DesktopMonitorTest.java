package dev.seekos.desktop;

import dev.seekos.storage.WorkspaceIndex;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(60)
class DesktopMonitorTest {
    @TempDir Path home;
    Path root, db;
    Monitor service;
    AtomicReference<Monitor.Status> state = new AtomicReference<>();

    @BeforeEach void setup() throws Exception {
        root = Files.createDirectory(home.resolve("Live 例")).toRealPath();
        db = home.resolve("local.sqlite");
        service = new Monitor(db, state::set);
    }

    @AfterEach void close() { service.close(); }

    private void expect(String query, int count) throws Exception {
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
        do {
            if (state.get().label().startsWith("Watching") && service.index.search(query).size() == count) return;
            Thread.sleep(80);
        } while (System.nanoTime() < until);
        fail("No committed transition for " + query + " / " + state.get().label());
    }

    @Test void automaticEditsPauseResumeRenameAndDelete() throws Exception {
        service.start(false);
        var file = Files.writeString(root.resolve("Note.md"), "initial");
        service.add(List.of(root));
        expect("initial", 1);
        Files.writeString(file, "modified");
        expect("modified", 1);
        service.pause(true);
        assertTrue(state.get().paused());
        Files.writeString(file, "offline");
        assertEquals(1, service.index.search("modified").size());
        assertTrue(service.index.search("offline").isEmpty());
        service.pause(false);
        expect("offline", 1);
        var moved = Files.move(file, root.resolve("Renamed.md"));
        Files.writeString(moved, "renamed");
        expect("renamed", 1);
        expect("offline", 0);
        assertEquals("Renamed.md", service.index.search("renamed").getFirst().name());
        Files.delete(moved);
        expect("renamed", 0);
    }

    @Test void pausedManualRefreshDuplicatePreventionAndRemoval() throws Exception {
        service.start(true);
        assertThrows(IOException.class, () -> service.add(List.of(root.resolve("missing"))));
        service.add(List.of(root));
        assertThrows(IOException.class, () -> service.add(List.of(root)));
        assertThrows(IOException.class, () -> service.add(List.of(Files.createDirectory(root.resolve("nested")))));
        assertTrue(service.index.search("").isEmpty());
        var note = Files.writeString(root.resolve("Note.txt"), "manual");
        service.refresh(null);
        assertTrue(state.get().paused());
        assertEquals(1, service.index.search("manual").size());
        service.remove(root);
        assertTrue(Files.exists(note));
        assertTrue(state.get().folders().isEmpty());
    }

    @Test void disconnectedRootKeepsIndexAndReconnects() throws Exception {
        service.start(true);
        Files.writeString(root.resolve("a.txt"), "hello");
        service.add(List.of(root));
        var detached = Files.move(root, root.resolveSibling("detached"));
        service.check();
        assertTrue(state.get().available().isEmpty());
        assertEquals(1, service.index.search("hello").size());
        Files.move(detached, root);
        service.check();
        assertEquals(List.of(root), state.get().available());
    }

    @Test void shutdownReleasesWriterAndRestartReconciles() throws Exception {
        service.start(false);
        var note = Files.writeString(root.resolve("Note.txt"), "before");
        service.add(List.of(root));
        expect("before", 1);
        service.close();
        Files.writeString(note, "after");
        assertEquals(1, new WorkspaceIndex(db).search("before").size());
        service = new Monitor(db, state::set);
        service.start(false);
        expect("after", 1);
    }
}
