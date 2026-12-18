package dev.seekos.cli;

import dev.seekos.search.FolderScanner;
import dev.seekos.search.TextIndex;
import dev.seekos.storage.IndexStore;
import dev.seekos.storage.SqliteIndexStore;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.FileSystemException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

public final class SeekOsCli {
    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        boolean persistent = args.length == 4 && args[2].equals("--db")
                && (args[0].equals("index") || args[0].equals("search"));
        if ((!persistent && args.length != 2) || Arrays.stream(args).anyMatch(String::isBlank)) {
            err.println("""
                    Usage: java -jar target/seekos.jar <folder> "search terms"
                           java -jar target/seekos.jar index <folder> --db <database>
                           java -jar target/seekos.jar search "search terms" --db <database>""");
            return 2;
        }
        try {
            if (!persistent) {
                var scan = new FolderScanner().scan(Path.of(args[0]));
                out.printf("Indexed %d files | Skipped %d | ", scan.indexed(), scan.skipped());
                printHits(scan.index().search(args[1]), out);
            } else {
                IndexStore store = new SqliteIndexStore(Path.of(args[3]));
                if (args[0].equals("index")) {
                    var result = store.refresh(Path.of(args[1]));
                    out.printf("New %d | Changed %d | Skipped %d | Unchanged %d | Deleted %d | folder-%d%n",
                            result.added(), result.changed(), result.skipped(), result.unchanged(),
                            result.deleted(), result.folderId());
                } else {
                    printHits(store.search(args[1]), out);
                }
            }
            return 0;
        } catch (FileSystemException e) {
            err.println("Cannot access folder or database. Check paths and permissions.");
            return 1;
        } catch (IOException e) {
            err.println(e.getMessage());
            return 1;
        } catch (InvalidPathException | SecurityException e) {
            err.println("Invalid or inaccessible path.");
            return 1;
        }
    }

    private static void printHits(List<TextIndex.Hit> hits, PrintStream out) {
        out.printf("Matches %d%n", hits.size());
        for (var hit : hits) out.printf("%s:%d%n", hit.file(), hit.line());
    }
}
