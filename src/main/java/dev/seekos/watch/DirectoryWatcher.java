package dev.seekos.watch;

import dev.seekos.indexing.IndexingStats;
import dev.seekos.indexing.IndexingTask.Operation;
import dev.seekos.search.FolderScanner;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import static java.nio.file.FileVisitResult.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;
import static java.nio.file.StandardWatchEventKinds.*;

/** Only captures hints. Parsing, waiting for debounce and database work happen elsewhere. */
final class DirectoryWatcher implements AutoCloseable {
    private record Directory(Path root, Path path) {}
    private final WatchService watch;
    private final Map<WatchKey, Directory> keys = new ConcurrentHashMap<>();
    private final Map<WatchKey, Set<Path>> selected = new ConcurrentHashMap<>();
    private final Path database;
    private final EventBuffer buffer;
    private final IndexingStats stats;

    DirectoryWatcher(Path database, EventBuffer buffer, IndexingStats stats) throws IOException {
        this.database = database;
        this.buffer = buffer;
        this.stats = stats;
        watch = FileSystems.getDefault().newWatchService();
    }

    // Siblings share one watch key. Never traverse the parent or enqueue unselected files.
    void registerFile(Path file) throws IOException {
        Path parent = file.getParent();
        if (!new FolderScanner().root(parent).equals(parent)) throw new IOException("File location changed.");
        WatchKey key = parent.register(watch, ENTRY_CREATE, ENTRY_MODIFY, ENTRY_DELETE);
        selected.computeIfAbsent(key, k -> ConcurrentHashMap.newKeySet()).add(file);
    }

    void register(Path root) throws IOException {
        if (!Files.isDirectory(root, NOFOLLOW_LINKS) || !root.toRealPath().equals(root)) {
            throw new IOException("Monitored root unavailable.");
        }
        Set<WatchKey> live = new HashSet<>();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                if (Thread.currentThread().isInterrupted()) throw new IOException("Registration cancelled.");
                if (!dir.equals(root) && FolderScanner.excludedDirectory(dir)) return SKIP_SUBTREE;
                if (!dir.toRealPath().equals(dir)) throw new IOException("Directory changed during registration.");
                WatchKey key = dir.register(watch, ENTRY_CREATE, ENTRY_MODIFY, ENTRY_DELETE);
                keys.put(key, new Directory(root, dir));
                live.add(key);
                return CONTINUE;
            }
        });
        keys.forEach((key, directory) -> {
            if (root.equals(directory.root()) && !live.contains(key)) {
                keys.remove(key);
                key.cancel();
            }
        });
    }

    void listen() throws InterruptedException {
        try {
            while (!Thread.currentThread().isInterrupted()) {
                WatchKey key = watch.take();
                Directory dir = keys.get(key);
                Set<Path> files = selected.get(key);
                for (WatchEvent<?> event : key.pollEvents()) {
                    if (files != null) {
                        if (event.kind() == OVERFLOW) files.forEach(buffer::rescan);
                        else {
                            Path file = ((Path) key.watchable()).resolve((Path) event.context()).normalize();
                            if (files.contains(file)) {
                                stats.event(event.count());
                                buffer.rescan(file);
                            }
                        }
                        continue;
                    }
                    if (dir == null) continue;
                    stats.event(event.count());
                    if (event.kind() == OVERFLOW) buffer.rescan(dir.root());
                    else handle(dir, event);
                }
                if (!key.reset()) {
                    keys.remove(key);
                    if (files != null) {
                        selected.remove(key);
                        files.forEach(buffer::rescan);
                    }
                    if (dir != null) buffer.rescan(dir.root());
                }
            }
        } catch (ClosedWatchServiceException closed) {
            // close() deliberately wakes take().
        }
    }

    private void handle(Directory dir, WatchEvent<?> event) {
        Path file = dir.path().resolve((Path) event.context()).normalize();
        if (!file.startsWith(dir.root()) || FolderScanner.databaseFile(file, database)
                || FolderScanner.excludedDirectory(file)) {
            stats.ignored(event.count());
            return;
        }
        if (Files.isDirectory(file, NOFOLLOW_LINKS)) {
            if (event.kind() == ENTRY_CREATE) buffer.rescan(dir.root());
            else stats.ignored(event.count());
            return;
        }
        if (event.kind() == ENTRY_DELETE && keys.containsValue(new Directory(dir.root(), file))) {
            buffer.rescan(dir.root());
            return;
        }
        if (!FolderScanner.supported(file)) {
            stats.ignored(event.count());
            return;
        }
        Operation op = event.kind() == ENTRY_DELETE ? Operation.DELETE
                : event.kind() == ENTRY_CREATE ? Operation.CREATE : Operation.MODIFY;
        stats.coalesced(event.count() - 1);
        buffer.change(dir.root(), file, op);
    }

    @Override public void close() throws IOException {
        watch.close();
        keys.clear();
        selected.clear();
    }
}
