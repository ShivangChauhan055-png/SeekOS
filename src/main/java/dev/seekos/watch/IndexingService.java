package dev.seekos.watch;

import dev.seekos.indexing.IndexingConfig;
import dev.seekos.indexing.IndexingStats;
import dev.seekos.search.FolderScanner;
import dev.seekos.storage.DatabaseWriter;
import dev.seekos.storage.IndexStore;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Single-use service. Construct a new instance to restart and reconcile offline changes. */
public final class IndexingService implements AutoCloseable {
    public enum State { STARTING, INDEXING, WATCHING, STOPPING, STOPPED, FAILED }

    public record Commit(IndexStore.Refresh delta, boolean initial, State state, long indexedFiles, long durationMillis) {}

    private final Consumer<Commit> commits;
    private final IndexingConfig config;
    private final Path database;
    private final List<Path> directories;
    private final Set<Path> singleFiles;
    private final Consumer<String> listener;
    private final IndexingStats stats = new IndexingStats();
    private final CountDownLatch done = new CountDownLatch(1);
    private final Thread coordinator;
    private volatile EventBuffer events;
    private volatile boolean stopping;

    /** Enqueue an explicit reconciliation on the same writer as live events. */
    public boolean refresh(Path root) {
        var buffer = events;
        if (buffer == null || stopping || state == State.FAILED || !directories.contains(root)) return false;
        buffer.rescan(root);
        return true;
    }
    private volatile State state = State.STOPPED;
    private volatile IOException failure;

    public IndexingService(List<Path> roots, Path database, IndexingConfig config, Consumer<String> listener) {
        this(roots, database, config, listener, event -> {});
    }

    public IndexingService(List<Path> roots, Path database, IndexingConfig config, Consumer<String> listener,
                           Consumer<Commit> commits) {
        this(roots, database, config, listener, commits, Set.of());
    }

    public IndexingService(List<Path> roots, Path database, IndexingConfig config, Consumer<String> listener,
                           Consumer<Commit> commits, Set<Path> singleFiles) {
        this.singleFiles = Set.copyOf(singleFiles);
        this.commits = commits;
        if (roots.isEmpty()) throw new IllegalArgumentException("Select at least one folder.");
        this.directories = List.copyOf(roots);
        this.database = database.toAbsolutePath().normalize();
        this.config = config;
        this.listener = listener;
        coordinator = Thread.ofPlatform().name("seekos-coordinator").daemon().unstarted(this::run);
    }

    public synchronized void start() {
        if (stopping || coordinator.getState() != Thread.State.NEW) throw new IllegalStateException("Already started.");
        state = State.STARTING;
        coordinator.start();
    }

    public State state() { return state; }
    public IndexingStats.Snapshot statistics() { return stats.snapshot(); }

    public void await() throws IOException, InterruptedException {
        done.await();
        if (failure != null) throw failure;
    }

    private List<Path> roots() throws IOException {
        var scanner = new FolderScanner();
        List<Path> paths = new ArrayList<>();
        for (Path path : directories) {
            boolean single = singleFiles.contains(path);
            Path root = single ? path : scanner.root(path);
            if (single && (!FolderScanner.supported(path) || !scanner.root(path.getParent()).equals(path.getParent())))
                throw new IOException("Selected file location changed.");
            if (!single && root.getFileName() != null && FolderScanner.excludedDirectory(root.getFileName())) {
                throw new IOException("Cannot watch an excluded directory.");
            }
            if (paths.stream().anyMatch(p -> p.startsWith(root) || root.startsWith(p))) {
                throw new IOException("Choose separate, non-overlapping watch roots.");
            }
            paths.add(root);
        }
        return paths;
    }

    private void run() {
        try {
            listener.accept("STARTING");
            var roots = roots();
            Files.createDirectories(database.getParent());
            Path db = database.getParent().toRealPath().resolve(database.getFileName());
            var buffer = new EventBuffer(roots, config, stats);
            events = buffer;
            try (var writer = new DatabaseWriter(db, config, stats);
                 var watcher = new DirectoryWatcher(db, buffer, stats)) {
                for (Path root : roots) register(watcher, root);
                Thread receiver = Thread.ofPlatform().name("seekos-events").daemon().start(() -> {
                    try {
                        watcher.listen();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    } finally {
                        if (!stopping) coordinator.interrupt();
                    }
                });
                try {
                    monitor(roots, buffer, watcher, writer);
                } finally {
                    Thread.interrupted();
                    receiver.interrupt();
                    receiver.join(1000);
                }
            }
        } catch (IOException | InterruptedException | RuntimeException e) {
            if (!stopping) failure = new IOException("Monitoring failed. Check folders, database and watch limits.", e);
        } finally {
            events = null;
            state = failure == null ? State.STOPPED : State.FAILED;
            done.countDown();
        }
    }

    private void register(DirectoryWatcher watcher, Path source) throws IOException {
        if (singleFiles.contains(source)) watcher.registerFile(source);
        else watcher.register(source);
    }

    private void monitor(List<Path> roots, EventBuffer buffer, DirectoryWatcher watcher, DatabaseWriter writer)
            throws InterruptedException, IOException {
        Set<Path> initial = new HashSet<>(roots);
        Map<Path, Integer> failures = new HashMap<>();
        while (!stopping) {
            var batch = buffer.take();
            if (stopping) return;
            Path root = batch.root();
            state = State.INDEXING;
            listener.accept(batch.full() ? "INDEXING full" : "INDEXING changes");
            try {
                if (batch.full()) register(watcher, root);
                var result = writer.submit(batch, singleFiles.contains(root));
                failures.remove(root);
                buffer.finished(batch);
                boolean first = initial.remove(root);
                if (initial.isEmpty()) state = State.WATCHING;
                var s = statistics();
                commits.accept(new Commit(result, first, state, s.indexedFiles(), s.durationMillis()));
                listener.accept(String.format(Locale.ROOT,
                        "%s folder-%d new=%d changed=%d skipped=%d unchanged=%d deleted=%d files=%d "
                        + "peak=%d events=%d coalesced=%d durationMs=%d files/s=%.1f",
                        state, result.folderId(), result.added(), result.changed(), result.skipped(),
                        result.unchanged(), result.deleted(), s.indexedFiles(), s.peakWorkers(), s.events(),
                        s.coalesced(), s.durationMillis(), s.filesPerSecond()));
                if (!stats.diagnostics().isEmpty()) listener.accept("Diagnostics (session) " + stats.diagnostics());
            } catch (IOException e) {
                if (stopping) return;
                if (!batch.current().getAsBoolean()) {
                    stats.superseded();
                    buffer.retry(root, config.debounceMillis());
                    continue;
                }
                int count = failures.merge(root, 1, Integer::sum);
                if (count > 2 && initial.contains(root)) throw e;
                listener.accept("Refresh failed. Last committed data retained. Check permissions and locks.");
                buffer.retry(root, count <= 2 ? count * 250L : config.reconcileSeconds() * 1000L);
                if (initial.isEmpty()) state = State.WATCHING;
            }
        }
    }

    @Override public void close() {
        synchronized (this) {
            if (!stopping && done.getCount() != 0) {
                stopping = true;
                if (coordinator.getState() == Thread.State.NEW) {
                    done.countDown();
                    return;
                }
                state = State.STOPPING;
                coordinator.interrupt();
            }
        }
        if (Thread.currentThread() == coordinator) return;
        try {
            done.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
