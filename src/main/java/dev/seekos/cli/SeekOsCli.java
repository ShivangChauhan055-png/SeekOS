package dev.seekos.cli;

import dev.seekos.search.FolderScanner;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

public final class SeekOsCli {
    public static void main(String[] args) {
        System.exit(run(args, System.out, System.err));
    }

    static int run(String[] args, PrintStream out, PrintStream err) {
        if (args.length != 2 || args[0].isBlank() || args[1].isBlank()) {
            err.println("Usage: java -jar target/seekos.jar <folder> \"search terms\"");
            return 2;
        }
        try {
            var scan = new FolderScanner().scan(Path.of(args[0]));
            var hits = scan.index().search(args[1]);
            out.printf("Indexed %d files | Skipped %d | Matches %d%n",
                       scan.indexed(), scan.skipped(), hits.size());
            for (var hit : hits) out.printf("%s:%d%n", hit.file(), hit.line());
            return 0;
        } catch (IOException | InvalidPathException | SecurityException e) {
            err.println("Cannot scan folder. " + e.getMessage());
            return 1;
        }
    }
}
