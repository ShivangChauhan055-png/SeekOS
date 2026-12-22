package dev.seekos.benchmark;

import dev.seekos.search.*;
import dev.seekos.storage.SqliteIndexStore;
import dev.seekos.storage.WorkspaceIndex;
import dev.seekos.storage.WorkspaceIndex.Hit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Opt-in experiment. Nothing reads the desktop profile or takes a real folder as input. */
public final class SearchBenchmark {
    static final List<String> QUERIES = List.of("item17", "graph", "binary search", "neverpresent");
    private static final int SEED = 62026;
    enum Mode { SCAN, INDEXED, FIRST, WARM, RANK }
    record Row(String path, int line) {}
    record Trial(int round, String query, Mode mode, int matches, long nanos) {}

    private final FolderScanner scanner = new FolderScanner();
    private final Path root;
    private final WorkspaceIndex index;

    SearchBenchmark(Path root, Path db) {
        this.root = root;
        index = new WorkspaceIndex(db);
    }

    static void generate(Path root, int files) throws IOException {
        Random random = new Random(SEED);
        for (int i = 0; i < files; i++) {
            String name = i % 20 == 0 ? "BinarySearch-" : "Notes-";
            String text = "Graph résumé item" + i + " group" + random.nextInt(50) + "\n"
                    + (i % 4 == 0 ? "binary" : "linear") + " algorithm\n"
                    + (i % 5 == 0 ? "search" : "tree") + " practice\n";
            Files.writeString(root.resolve(name + i + ".txt"), text, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE_NEW);
        }
    }

    private List<Row> scan(SearchQuery query) throws IOException {
        var rows = new ArrayList<Row>();
        for (var file : scanner.completeListing(root)) {
            var first = Tokenizer.firstLines(scanner.read(file).lines());
            if (first.keySet().containsAll(query.words())) {
                int line = query.words().stream().mapToInt(first::get).min().orElseThrow();
                rows.add(new Row(root.relativize(file).toString(), line));
            }
        }
        rows.sort(Comparator.comparing(Row::path));
        return List.copyOf(rows);
    }

    private List<Row> canonical(List<Hit> hits) {
        var rows = new ArrayList<Row>();
        for (var hit : hits) rows.add(new Row(hit.relative().toString(), hit.result().line()));
        rows.sort(Comparator.comparing(Row::path));
        return List.copyOf(rows);
    }

    List<Trial> measure(int warmup, int rounds) throws IOException {
        var data = new ArrayList<Trial>();
        var queries = new ArrayList<>(QUERIES);
        var modes = new ArrayList<>(List.of(Mode.values()));
        for (int round = 1 - warmup; round <= rounds; round++) {
            Collections.rotate(queries, 1);
            for (String text : queries) {
                var query = SearchQuery.parse(text);
                Collections.rotate(modes, 1);
                var results = new EnumMap<Mode, List<Row>>(Mode.class);
                for (var mode : modes) {
                    List<Hit> input = List.of();
                    if (mode == Mode.FIRST || mode == Mode.WARM) index.cache().clear();
                    if (mode == Mode.WARM) index.search(query, true);
                    if (mode == Mode.RANK) input = index.search(query, false);
                    var before = index.cache().stats();
                    List<Row> rows;
                    long start = System.nanoTime();
                    long elapsed;
                    if (mode == Mode.RANK) {
                        var ordered = new Relevance(query).rank(input, Hit::result);
                        elapsed = System.nanoTime() - start;
                        rows = canonical(ordered);
                    } else {
                        rows = mode == Mode.SCAN ? scan(query) : canonical(index.search(query, mode != Mode.INDEXED));
                        elapsed = System.nanoTime() - start;
                    }
                    var after = index.cache().stats();
                    if (after.hits() - before.hits() != (mode == Mode.WARM ? 1 : 0)
                            || after.misses() - before.misses() != (mode == Mode.FIRST ? 1 : 0)) {
                        throw new IllegalStateException("Unexpected cache path in " + mode);
                    }
                    results.put(mode, rows);
                    if (round > 0) data.add(new Trial(round, text, mode, rows.size(), elapsed));
                }
                for (var mode : modes) {
                    if (!results.get(mode).equals(results.get(Mode.SCAN))) {
                        throw new IllegalStateException("File or line mismatch for " + text + " / " + mode);
                    }
                }
            }
        }
        return List.copyOf(data);
    }

    private static long size(Path path) throws IOException {
        return Files.exists(path) ? Files.size(path) : 0;
    }

    static void run(int files, Path output) throws IOException {
        if (!Set.of(1000, 5000, 10000).contains(files)) throw new IllegalArgumentException("Use 1000, 5000 or 10000.");
        Path temp = Files.createTempDirectory("seekos-synthetic-");
        try {
            Path root = Files.createDirectory(temp.resolve("input")).toRealPath();
            Path db = temp.resolve("index.sqlite");
            long start = System.nanoTime();
            generate(root, files);
            double creation = (System.nanoTime() - start) / 1e6;
            start = System.nanoTime();
            var delta = new SqliteIndexStore(db).refresh(root);
            double indexing = (System.nanoTime() - start) / 1e6;
            if (delta.added() != files || delta.skipped() != 0) throw new IllegalStateException("Incomplete index.");
            var trials = new SearchBenchmark(root, db).measure(3, 20);
            long main = size(db), wal = size(Path.of(db + "-wal")), shm = size(Path.of(db + "-shm"));
            var raw = new StringBuilder("files,round,query,mode,matches,nanoseconds\n");
            for (var t : trials) raw.append(files).append(',').append(t.round()).append(',').append(t.query())
                    .append(',').append(t.mode()).append(',').append(t.matches()).append(',').append(t.nanos()).append('\n');
            var summary = new StringBuilder("files,mode,samples,p50_ms,p95_ms\n");
            for (var mode : Mode.values()) {
                var window = new LatencyWindow(trials.size());
                trials.stream().filter(t -> t.mode() == mode).forEach(t -> window.record(t.nanos()));
                var s = window.snapshot();
                summary.append(String.format(Locale.ROOT, "%d,%s,%d,%.6f,%.6f%n",
                        files, mode, s.count(), s.p50()/1e6, s.p95()/1e6));
            }
            var environment = String.format(Locale.ROOT,
                    "files=%d%nseed=%d%ngeneration_ms=%.3f%nindex_ms=%.3f%nfiles_per_second=%.2f%n"
                    + "db_bytes=%d%nwal_bytes=%d%nshm_bytes=%d%ntotal_bytes=%d%n"
                    + "os=%s %s%njava=%s %s%nprocessors=%d%nmax_heap_bytes=%d%n",
                    files, SEED, creation, indexing, files * 1000 / indexing, main, wal, shm, main + wal + shm,
                    System.getProperty("os.name"), System.getProperty("os.arch"), System.getProperty("java.vendor"),
                    System.getProperty("java.version"), Runtime.getRuntime().availableProcessors(), Runtime.getRuntime().maxMemory());
            Files.createDirectories(output);
            Files.writeString(output.resolve(files + "-samples.csv"), raw, StandardOpenOption.CREATE_NEW);
            Files.writeString(output.resolve(files + "-summary.csv"), summary, StandardOpenOption.CREATE_NEW);
            Files.writeString(output.resolve(files + "-run.txt"), environment, StandardOpenOption.CREATE_NEW);
            System.out.print(environment + summary);
        } finally {
            try (var paths = Files.walk(temp)) {
                for (var path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 2) throw new IllegalArgumentException("Supply file count and an unused output directory.");
        run(Integer.parseInt(args[0]), Path.of(args[1]));
    }
}
