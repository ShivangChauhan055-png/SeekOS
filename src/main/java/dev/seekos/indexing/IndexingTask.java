package dev.seekos.indexing;

import dev.seekos.extract.DocumentData;
import dev.seekos.extract.JavaAnalyzer;
import dev.seekos.extract.PdfAnalyzer;
import dev.seekos.extract.PdfLimits;
import dev.seekos.search.FolderScanner;
import org.apache.pdfbox.io.RandomAccessReadBufferedFile;
import dev.seekos.search.Tokenizer;

import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Map;
import java.util.Objects;

import static dev.seekos.extract.DocumentData.State.*;

/** Events are hints. The state on disk decides what to publish, even for DELETE. */
public record IndexingTask(Path root, Path file, Operation operation, long generation, byte[] previous) {
    public enum Operation { CREATE, MODIFY, DELETE, REINDEX }
    public enum Status { NEW, CHANGED, UNCHANGED, ABSENT, SKIPPED, REJECTED }

    public record Result(IndexingTask task, Status status, long size, long modified,
                         byte[] hash, Map<String, Integer> words, DocumentData data) {}

    public Result process(FolderScanner scanner) throws InterruptedException {
        for (int attempt = 0; attempt < 3; attempt++) {
            try {
                FolderScanner.checkParents(root, file);
                BasicFileAttributes attr;
                try {
                    attr = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    if (!attr.isRegularFile()) return empty(Status.ABSENT);
                } catch (NoSuchFileException missing) {
                    // Missing parents require a full reconciliation, never a guessed tree deletion.
                    FolderScanner.checkParents(root, file);
                    if (operation != Operation.REINDEX) return empty(Status.ABSENT);
                    throw missing;
                }
                String type = DocumentData.type(file.toString());
                if (type.equals("pdf")) {
                    Result pdf = readPdf(attr, PdfLimits.configured());
                    if (pdf.data().state() != INVALID_PDF || attempt == 2) return pdf;
                    throw new IOException("Retry incomplete PDF.");
                }
                var source = scanner.read(file);
                FolderScanner.checkParents(root, file);
                byte[] digest = MessageDigest.getInstance("SHA-256").digest(source.bytes());
                boolean same = Arrays.equals(previous, digest);
                Status status = same ? Status.UNCHANGED : previous == null ? Status.NEW : Status.CHANGED;
                var data = DocumentData.empty(OK);
                Map<String, Integer> terms = Map.of();
                if (!same) {
                    var lines = source.lines();
                    terms = Tokenizer.firstLines(lines);
                    if (type.equals("java")) data = JavaAnalyzer.analyze(String.join("\n", lines));
                }
                return new Result(this, status, source.bytes().length, source.modifiedMillis(), digest, terms, data);
            } catch (IOException e) {
                if (attempt < 2) Thread.sleep(40L << attempt);
            } catch (NoSuchAlgorithmException e) {
                throw new IllegalStateException("SHA-256 unavailable", e);
            }
        }
        return empty(Status.SKIPPED);
    }

    private Result readPdf(BasicFileAttributes before, PdfLimits limits)
            throws IOException, NoSuchAlgorithmException, InterruptedException {
        long ceiling = limits.maxMiB() * 1024L * 1024;
        if (before.size() > ceiling) return rejected(DocumentData.empty(LIMIT));
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        byte[] hash;
        DocumentData data;
        boolean same;
        try (var input = new RandomAccessReadBufferedFile(file)) {
            byte[] block = new byte[64 * 1024];
            long length = 0;
            int n;
            while ((n = input.read(block, 0, block.length)) > 0) {
                if (Thread.interrupted()) throw new InterruptedException();
                length += n;
                if (length > ceiling) throw new IOException("PDF grew while reading.");
                sha.update(block, 0, n);
            }
            if (length != before.size()) throw new IOException("PDF changed during read.");
            hash = sha.digest();
            same = Arrays.equals(previous, hash);
            input.seek(0);
            data = same ? DocumentData.empty(OK) : PdfAnalyzer.analyze(input, limits);
        }
        FolderScanner.checkParents(root, file);
        var after = Files.readAttributes(file, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!after.isRegularFile() || before.size() != after.size()
                || !before.lastModifiedTime().equals(after.lastModifiedTime())
                || !Objects.equals(before.fileKey(), after.fileKey())) {
            throw new IOException("PDF changed during extraction.");
        }
        if (data.state() != OK && data.state() != NO_TEXT) return rejected(data);
        Status status = same ? Status.UNCHANGED : previous == null ? Status.NEW : Status.CHANGED;
        return new Result(this, status, after.size(), after.lastModifiedTime().toMillis(), hash, Map.of(), data);
    }

    private Result rejected(DocumentData data) {
        return new Result(this, Status.REJECTED, 0, 0, null, Map.of(), data);
    }

    public Result empty(Status status) {
        return new Result(this, status, 0, 0, null, Map.of(), DocumentData.empty(OK));
    }
}
