package dev.seekos.search;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;

import static java.nio.file.FileVisitResult.*;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

public final class FolderScanner {
    private static final int MAX_BYTES = 2 * 1024 * 1024;
    private static final Set<String> EXCLUDED = Set.of("target", "node_modules", "build", "out");

    public record Scan(TextIndex index, int indexed, int skipped) {}
    private record Listing(List<Path> files, int skipped) {}

    public record Source(byte[] bytes, long modifiedMillis) {
        public List<String> lines() throws IOException {
            // Reject malformed UTF-8 rather than silently indexing replacement characters.
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes))
                    .toString().lines().toList();
        }
    }

    public Path root(Path directory) throws IOException {
        Path path = directory.toAbsolutePath().normalize();
        if (!Files.isDirectory(path, NOFOLLOW_LINKS) || !Files.isReadable(path)) {
            throw new IOException("Choose a readable folder, not a symbolic link.");
        }
        return path.toRealPath();
    }

    public Scan scan(Path directory) throws IOException {
        Path root = root(directory);
        Listing listing = walk(root, false);
        TextIndex index = new TextIndex();
        int indexed = 0;
        int skipped = listing.skipped();
        for (Path file : listing.files()) {
            // The two-argument P1 scan is a UTF-8 text demo. PDF search uses the persistent index.
            if (file.toString().toLowerCase(Locale.ROOT).endsWith(".pdf")) continue;
            try {
                index.add(root.relativize(file), read(file).lines());
                indexed++;
            } catch (IOException e) {
                skipped++;
            }
        }
        return new Scan(index, indexed, skipped);
    }

    /** A partial listing cannot establish that an indexed file was deleted. */
    public List<Path> completeListing(Path root) throws IOException {
        return walk(root, true).files();
    }

    public static boolean excludedDirectory(Path directory) {
        String name = directory.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.startsWith(".") || EXCLUDED.contains(name);
    }

    public static boolean supported(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return !name.startsWith(".") &&
                (name.endsWith(".txt") || name.endsWith(".md") || name.endsWith(".java") || name.endsWith(".pdf"));
    }

    public static boolean databaseFile(Path file, Path db) {
        return file.equals(db) || file.equals(Path.of(db + "-journal"))
                || file.equals(Path.of(db + "-shm")) || file.equals(Path.of(db + "-wal"));
    }

    /** A directory may have been replaced by a link after a watch key was registered. */
    public static void checkParents(Path root, Path file) throws IOException {
        if (!file.startsWith(root) || file.equals(root) || !file.equals(file.normalize()) || !supported(file)) {
            throw new IOException("Outside root or unsupported path.");
        }
        Path parent = root;
        if (!Files.isDirectory(root, NOFOLLOW_LINKS)) throw new IOException("Root unavailable.");
        for (Path part : root.relativize(file.getParent())) {
            if (part.toString().isEmpty()) continue;
            parent = parent.resolve(part);
            if (excludedDirectory(part) || !Files.isDirectory(parent, NOFOLLOW_LINKS)) {
                throw new IOException("Directory changed during indexing.");
            }
        }
    }

    private Listing walk(Path root, boolean requireComplete) throws IOException {
        class Visitor extends SimpleFileVisitor<Path> {
            final List<Path> files = new ArrayList<>();
            int skipped;

            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (root.equals(dir)) return CONTINUE;
                return excludedDirectory(dir) ? SKIP_SUBTREE : CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (file.equals(root)) throw new IOException("Folder changed during scan.");
                if (Thread.currentThread().isInterrupted()) throw new IOException("Scan cancelled.");
                if (attrs.isRegularFile() && supported(file)) {
                    files.add(file);
                }
                return CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException error) throws IOException {
                if (file.equals(root) || requireComplete) throw error;
                skipped++;
                return CONTINUE;
            }
        }
        var visitor = new Visitor();
        Files.walkFileTree(root, visitor);
        return new Listing(visitor.files, visitor.skipped);
    }

    public Source read(Path file) throws IOException {
        var before = Files.readAttributes(file, BasicFileAttributes.class, NOFOLLOW_LINKS);
        if (!before.isRegularFile() || before.size() > MAX_BYTES) {
            throw new IOException("Not a supported regular file or too large.");
        }
        try (var input = Files.newInputStream(file, NOFOLLOW_LINKS)) {
            byte[] bytes = input.readNBytes(MAX_BYTES + 1);
            var after = Files.readAttributes(file, BasicFileAttributes.class, NOFOLLOW_LINKS);
            if (bytes.length != before.size() || after.size() != before.size() ||
                    !before.lastModifiedTime().equals(after.lastModifiedTime()) ||
                    !Objects.equals(before.fileKey(), after.fileKey())) {
                throw new IOException("File changed during read.");
            }
            return new Source(bytes, after.lastModifiedTime().toMillis());
        }
    }
}
