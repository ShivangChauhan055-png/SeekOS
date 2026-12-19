package dev.seekos.indexing;

import dev.seekos.search.FolderScanner;
import dev.seekos.search.Tokenizer;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Map;

/** Events are hints. The state on disk decides what to publish, even for DELETE. */
public record IndexingTask(Path root, Path file, Operation operation, long generation, byte[] previous) {
    public enum Operation { CREATE, MODIFY, DELETE, REINDEX }
    public enum Status { NEW, CHANGED, UNCHANGED, ABSENT, SKIPPED }

    public record Result(IndexingTask task, Status status, long size, long modified,
                         byte[] hash, Map<String, Integer> words) {}

    public Result process(FolderScanner scanner) throws InterruptedException {
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                FolderScanner.checkParents(root, file);
                try {
                    var attr = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    if (!attr.isRegularFile()) return empty(Status.ABSENT);
                } catch (NoSuchFileException missing) {
                    // Missing parents require a full reconciliation, never a guessed tree deletion.
                    FolderScanner.checkParents(root, file);
                    if (operation != Operation.REINDEX) return empty(Status.ABSENT);
                    throw missing;
                }
                var source = scanner.read(file);
                FolderScanner.checkParents(root, file);
                byte[] digest = MessageDigest.getInstance("SHA-256").digest(source.bytes());
                boolean same = Arrays.equals(previous, digest);
                Status status = same ? Status.UNCHANGED : previous == null ? Status.NEW : Status.CHANGED;
                var terms = same ? Map.<String, Integer>of() : Tokenizer.firstLines(source.lines());
                return new Result(this, status, source.bytes().length, source.modifiedMillis(), digest, terms);
            } catch (IOException e) {
                if (attempt < 2) Thread.sleep(40L << attempt);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("SHA-256 unavailable", e);
            }
        }
        return empty(Status.SKIPPED);
    }

    public Result empty(Status status) {
        return new Result(this, status, 0, 0, null, Map.of());
    }
}
