package dev.seekos.cli;

import dev.seekos.indexing.IndexingConfig;
import dev.seekos.indexing.IndexingStats;
import dev.seekos.search.FolderScanner;
import dev.seekos.search.TextIndex;
import dev.seekos.search.SearchResult;
import dev.seekos.search.Relevance;
import dev.seekos.search.SearchQuery;
import dev.seekos.extract.PdfLimits;
import dev.seekos.storage.DatabaseWriter;
import dev.seekos.storage.SqliteIndexStore;
import dev.seekos.watch.IndexingService;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.*;
import java.util.*;

public final class SeekOsCli {
    private static final String HELP = """
            Usage: java -jar target/seekos.jar <folder> "search terms"
                   java -jar target/seekos.jar index <folder> --db <database> [options]
                   java -jar target/seekos.jar search "search terms" --db <database> [--sort relevance]
                   java -jar target/seekos.jar watch <folder> [more-folders] --db <database> [options]
            index and watch: --threads 1..16 --queue-size 1..4096
            watch only: --debounce-ms 1..60000 --reconcile-seconds 1..86400
            Persistent search: use whole words and filters separated by spaces (AND).
            type:java | type:pdf | type:md | type:txt
            Java names are case-sensitive: class:Student interface:Worker enum:Mode record:Pair
            method:binarySearch constructor:Student variable:counts calls:getOrDefault
            uses:HashMap new:HashMap imports:java.util.HashMap
            Example: search "deadlock type:pdf" --db data.sqlite
            PDF limits: -Dseekos.pdf.maxMiB=32 -Dseekos.pdf.maxPages=300 -Dseekos.pdf.maxChars=1000000
            -Dseekos.pdf.pageChars=64000 -Dseekos.pdf.cacheMiB=4 (place properties before -jar).
            Stop monitoring with Ctrl+C.""";

    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length == 1 && Set.of("--help", "-h", "help").contains(args[0])) {
            out.println(HELP);
            return 0;
        }
        try {
            if (Arrays.stream(args).anyMatch(String::isBlank)) throw new IllegalArgumentException("Blank argument.");
            if (args.length == 2) {
                Path folder = Path.of(args[0]);
                if (Set.of("watch", "index", "search").contains(args[0]) && !Files.isDirectory(folder)) {
                    throw new IllegalArgumentException("Missing --db and database path.");
                }
                var scan = new FolderScanner().scan(folder);
                out.printf("Indexed %d files | Skipped %d | ", scan.indexed(), scan.skipped());
                printHits(scan.index().search(args[1]), out);
                return 0;
            }
            Options options = parse(args);
            if (!args[0].equals("search")) PdfLimits.configured();
            switch (args[0]) {
                case "search" -> {
                    var hits = new SqliteIndexStore(options.database()).searchDetailed(args[1]);
                    if (options.ranked()) hits = new Relevance(SearchQuery.parse(args[1])).rank(hits, hit -> hit);
                    printResults(hits, out);
                }
                case "index" -> {
                    var stats = new IndexingStats();
                    try (var writer = new DatabaseWriter(options.database(), options.config(), stats)) {
                        var result = writer.refresh(Path.of(args[1]));
                        out.printf("New %d | Changed %d | Skipped %d | Unchanged %d | Deleted %d | folder-%d%n",
                                result.added(), result.changed(), result.skipped(), result.unchanged(),
                                result.deleted(), result.folderId());
                        if (!stats.diagnostics().isEmpty()) err.println("Diagnostics " + stats.diagnostics());
                    }
                }
                case "watch" -> watch(options, out);
            }
            return 0;
        } catch (FileSystemException e) {
            err.println("Cannot access folder or database. Check paths and permissions.");
        } catch (IOException e) {
            err.println(e.getMessage());
        } catch (InvalidPathException | SecurityException e) {
            err.println("Invalid or inaccessible path.");
        } catch (IllegalArgumentException e) {
            err.println(e.getMessage());
            err.println(HELP);
            return 2;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            err.println("Monitoring interrupted.");
        }
        return 1;
    }

    private record Options(List<Path> roots, Path database, IndexingConfig config, boolean ranked) {}

    private static Options parse(String[] args) {
        if (args.length < 4 || !Set.of("index", "search", "watch").contains(args[0])) {
            throw new IllegalArgumentException("Expected a command, input and database.");
        }
        boolean watch = args[0].equals("watch");
        boolean search = args[0].equals("search");
        List<Path> roots = new ArrayList<>();
        int i = 1;
        if (search) i++;
        else {
            while (i < args.length && !args[i].startsWith("--")) roots.add(Path.of(args[i++]));
            if (roots.isEmpty() || (!watch && roots.size() != 1)) {
                throw new IllegalArgumentException("Check the selected folders.");
            }
        }
        var defaults = IndexingConfig.defaults();
        int threads = defaults.threads(), size = defaults.queueSize();
        int debounce = defaults.debounceMillis(), period = defaults.reconcileSeconds();
        boolean ranked = false;
        Path database = null;
        Set<String> seen = new HashSet<>();
        while (i < args.length) {
            String flag = args[i++];
            if (!seen.add(flag) || i == args.length || args[i].startsWith("--")) {
                throw new IllegalArgumentException("Duplicate option or missing value.");
            }
            String value = args[i++];
            if (flag.equals("--db")) {
                database = Path.of(value);
                continue;
            }
            if (search) {
                if (!flag.equals("--sort") || !value.equals("relevance")) {
                    throw new IllegalArgumentException("Search accepts --db and optional --sort relevance.");
                }
                ranked = true;
                continue;
            }
            try {
                switch (flag) {
                    case "--threads" -> threads = Integer.parseInt(value);
                    case "--queue-size" -> size = Integer.parseInt(value);
                    case "--debounce-ms", "--reconcile-seconds" -> {
                        if (!watch) throw new IllegalArgumentException("Monitoring options require watch.");
                        if (flag.equals("--debounce-ms")) debounce = Integer.parseInt(value);
                        else period = Integer.parseInt(value);
                    }
                    default -> throw new IllegalArgumentException("Unknown option.");
                }
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Expected an integer option value.");
            }
        }
        if (database == null || database.toAbsolutePath().normalize().getFileName() == null) {
            throw new IllegalArgumentException("Specify --db with a file path.");
        }
        return new Options(roots, database, new IndexingConfig(threads, size, debounce, period), ranked);
    }

    private static void watch(Options options, PrintStream out) throws IOException, InterruptedException {
        var service = new IndexingService(options.roots(), options.database(), options.config(), out::println);
        Thread hook = new Thread(() -> {
            out.println("STOPPING");
            service.close();
            out.println(service.state());
        }, "seekos-shutdown");
        Runtime.getRuntime().addShutdownHook(hook);
        try (service) {
            service.start();
            service.await();
        } finally {
            try {
                Runtime.getRuntime().removeShutdownHook(hook);
            } catch (IllegalStateException shuttingDown) {
                // A shutdown hook is already running.
            }
        }
    }

    private static void printResults(List<SearchResult> hits, PrintStream out) {
        out.printf("Matches %d%n", hits.size());
        for (var hit : hits) {
            if (hit.page() != null) {
                out.printf("File: %s%nPage: %d%nPreview: %s%n", hit.file(), hit.page(), hit.preview());
            } else if (hit.line() == null) {
                out.println(hit.file());
            } else {
                out.printf("%s:%d", hit.file(), hit.line());
                for (var match : hit.symbols()) {
                    out.printf(" | %s:%s@%d", match.category(), match.name(), match.line());
                }
                out.println();
            }
        }
    }

    private static void printHits(List<TextIndex.Hit> hits, PrintStream out) {
        out.printf("Matches %d%n", hits.size());
        for (var hit : hits) out.printf("%s:%d%n", hit.file(), hit.line());
    }
}
