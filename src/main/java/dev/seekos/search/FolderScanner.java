package dev.seekos.search;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Locale;
import java.util.Set;
import static java.nio.file.FileVisitResult.*;

public final class FolderScanner {
    private static final long MAX_BYTES = 2L * 1024 * 1024;
    private static final Set<String> EXCLUDED = Set.of("target", "node_modules", "build", "out");
    public record Scan(TextIndex index, int indexed, int skipped) {}

    public Scan scan(Path directory) throws IOException {
        Path root = directory.toAbsolutePath().normalize();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS) || !Files.isReadable(root)) {
            throw new IOException("Choose a readable folder, not a symbolic link.");
        }
        TextIndex index = new TextIndex();
        class Visitor extends SimpleFileVisitor<Path> {
            int indexed;
            int skipped;

            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (root.equals(dir)) return CONTINUE;
                String name = dir.getFileName().toString().toLowerCase(Locale.ROOT);
                return name.startsWith(".") || EXCLUDED.contains(name) ? SKIP_SUBTREE : CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                if (!attrs.isRegularFile() || name.startsWith(".") ||
                    !(name.endsWith(".txt") || name.endsWith(".md") || name.endsWith(".java"))) {
                    return CONTINUE;
                }
                if (attrs.size() > MAX_BYTES) {
                    skipped++;
                    return CONTINUE;
                }
                try {
                    var lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                    index.add(root.relativize(file), lines);
                    indexed++;
                } catch (IOException e) {
                    skipped++;
                }
                return CONTINUE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException error) throws IOException {
                if (file.equals(root)) throw error;
                skipped++;
                return CONTINUE;
            }
        }
        var visitor = new Visitor();
        Files.walkFileTree(root, visitor);
        return new Scan(index, visitor.indexed, visitor.skipped);
    }
}
