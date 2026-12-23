package dev.seekos.desktop;

import dev.seekos.extract.PdfLimits;
import dev.seekos.indexing.IndexingConfig;
import dev.seekos.indexing.IndexingStats;
import dev.seekos.search.FolderScanner;
import dev.seekos.storage.DatabaseWriter;
import dev.seekos.storage.WorkspaceIndex;
import dev.seekos.storage.IndexStore;
import dev.seekos.watch.IndexingService;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

/** Control operations are serialized on one background executor. Watch events come from P3. */
final class Monitor implements AutoCloseable {
    record Status(List<Path> sources, Set<Path> singleFiles, List<Path> available, String label,
                  String detail, boolean paused, boolean committed) {
        List<Path> folders() { return sources.stream().filter(p -> !singleFiles.contains(p)).toList(); }
    }
    private volatile Set<Path> singleFiles = Set.of();
    private volatile long files;
    private volatile Performance.Batch lastBatch;
    private final Path db;
    final WorkspaceIndex index;
    private final Consumer<Status> listener;
    private volatile List<Path> sources = List.of();
    private volatile List<Path> available = List.of();
    private volatile boolean paused;
    private volatile long generation;
    private volatile String detail = "";
    private volatile IndexingService service;

    Monitor(Path db, Consumer<Status> listener) {
        this.db = db;
        index = new WorkspaceIndex(db);
        this.listener = listener;
    }

    void start(boolean paused) throws IOException {
        this.paused = paused;
        reload();
        connect();
    }

    private void reload() throws IOException {
        sources = index.initialize();
        singleFiles = index.singleFiles();
        files = index.fileCount();
    }

    private List<Path> accessible() {
        return sources.stream().filter(folder -> {
            // Keep listening for recreation even when a selected file was deleted.
            Path parent = singleFiles.contains(folder) ? folder.getParent() : folder;
            try { return new FolderScanner().root(parent).equals(parent); }
            catch (IOException | SecurityException e) { return false; }
        }).toList();
    }

    private void report(String label, boolean committed) {
        listener.accept(new Status(sources, singleFiles, available, label, detail, paused, committed));
    }

    private String idle() {
        if (sources.isEmpty()) return "Ready";
        if (paused) return "Monitoring paused";
        int missing = sources.size() - available.size();
        String kind = singleFiles.isEmpty() ? "folder" : singleFiles.size() == sources.size() ? "file" : "source";
        String watched = "Watching " + available.size() + " " + kind + (available.size() == 1 ? "" : "s");
        if (missing == 0) return watched;
        return available.isEmpty() ? "Source unavailable" : watched + " · " + missing + " unavailable";
    }

    private void disconnect() throws IOException {
        generation++;
        if (service == null) return;
        service.close();
        if (service.state() == IndexingService.State.STOPPING) throw new IOException("Waiting for the writer to stop.");
        service = null;
    }

    Performance.Library library() { return new Performance.Library(files, lastBatch); }
    void resetBatch() { lastBatch = null; }

    private void record(IndexStore.Refresh r, long total, long millis) {
        files = total;
        lastBatch = new Performance.Batch(r, millis);
        detail = total + (total == 1 ? " file indexed" : " files indexed") + "\nLast update   "
                + r.added() + " new · " + r.changed() + " changed · " + r.skipped() + " skipped · "
                + r.deleted() + " deleted";
    }

    private void connect() {
        available = accessible();
        if (paused || available.isEmpty()) { report(idle(), true); return; }
        long ticket = ++generation;
        detail = "";
        report("Indexing…", true);
        service = new IndexingService(available, db, IndexingConfig.defaults(), message -> {
            if (ticket != generation) return;
            if (message.startsWith("INDEXING")) report("Indexing…", false);
            else if (message.startsWith("Refresh failed")) report("Refresh failed", false);
            else if (message.startsWith("Diagnostics")) {
                detail += " · " + message;
                report(service != null && service.state() == IndexingService.State.WATCHING ? idle() : "Indexing…", false);
            }
        }, event -> {
            if (ticket != generation) return;
            var r = event.delta();
            record(r, event.indexedFiles(), event.durationMillis());
            boolean changed = r.added() + r.changed() + r.deleted() > 0;
            report(event.state() == IndexingService.State.WATCHING ? idle() : "Indexing…", event.initial() || changed);
        }, singleFiles);
        service.start();
    }

    void check() throws IOException {
        if (!accessible().equals(available)) {
            disconnect();
            connect();
        } else if (service != null && service.state() == IndexingService.State.FAILED) {
            disconnect();
            report("Indexing failed · refresh to retry", true);
        }
    }

    void add(List<Path> selections) throws IOException {
        var paths = new ArrayList<Path>();
        for (Path chosen : selections) {
            var folder = new FolderScanner().root(chosen);
            if (folder.getFileName() == null || FolderScanner.excludedDirectory(folder.getFileName()))
                throw new IOException("Choose a project or notes folder outside hidden and build directories.");
            paths.add(folder);
        }
        register(paths, false);
    }

    List<Path> addFiles(List<Path> selections) throws IOException {
        var paths = new LinkedHashSet<Path>();
        for (Path chosen : selections) {
            if (!Files.isRegularFile(chosen, LinkOption.NOFOLLOW_LINKS) || !Files.isReadable(chosen)
                    || !FolderScanner.supported(chosen))
                throw new IOException("Choose readable PDF, Java, TXT or Markdown files without symbolic links.");
            Path file = chosen.toRealPath();
            if (!FolderScanner.supported(file) || !Files.isReadable(file.getParent()))
                throw new IOException("Cannot monitor this file. Check permissions.");
            if (sources.stream().anyMatch(file::startsWith)) continue;
            if (file.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".pdf")) {
                int limit = PdfLimits.configured().maxMiB();
                if (Files.size(file) > limit * 1024L * 1024) throw new IOException("PDF exceeds " + limit + " MiB.");
            }
            paths.add(file);
        }
        var added = List.copyOf(paths);
        if (added.isEmpty()) throw new IOException("Already covered by a selected file or folder.");
        register(added, true);
        return added;
    }

    private void register(List<Path> paths, boolean single) throws IOException {
        for (Path path : paths) {
            for (Path p : sources) {
                if (p.startsWith(path) || path.startsWith(p) || Files.exists(p) && Files.isSameFile(p, path))
                    throw new IOException("Overlapping source. Remove the existing selection first.");
            }
        }
        disconnect();
        try {
            if (single) index.registerFiles(paths);
            else index.register(paths);
            reload();
        } finally { connect(); }
        if (paused) for (Path path : paths) refresh(path);
    }

    void remove(Path folder) throws IOException {
        disconnect();
        try {
            detail = "";
            index.remove(folder);
            reload();
        } finally { connect(); }
    }

    void pause(boolean value) throws IOException {
        if (value == paused) return;
        disconnect();
        paused = value;
        connect();
    }

    void refresh(Path selected) throws IOException {
        check();
        var targets = selected == null ? available : List.of(selected);
        if (!available.containsAll(targets) || targets.isEmpty()) throw new IOException("Source unavailable.");
        if (!paused) {
            if (service == null) connect();
            else for (Path root : targets) service.refresh(root);
            return;
        }
        report("Refreshing…", false);
        var stats = new IndexingStats();
        try (var writer = new DatabaseWriter(db, IndexingConfig.defaults(), stats)) {
            for (Path root : targets) {
                var r = writer.submit(new DatabaseWriter.Batch(root, 0, Map.of(), () -> true), singleFiles.contains(root));
                record(r, stats.snapshot().indexedFiles(), stats.snapshot().durationMillis());
            }
        } finally { report(idle(), true); }
    }

    @Override public void close() {
        generation++;
        if (service != null) service.close();
    }
}
