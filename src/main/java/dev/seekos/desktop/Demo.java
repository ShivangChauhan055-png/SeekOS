package dev.seekos.desktop;

import java.io.IOException;
import java.nio.file.*;
import java.util.List;

/** Only called by the explicit Try demo action. Each run gets disposable copies. */
final class Demo {
    private static final List<String> FILES = List.of(
            "Codeforces/Algorithms/BinarySearch.java", "Codeforces/Templates/LowerBound.java",
            "Codeforces/Maps/Frequency.java", "Study notes/DSA/Algorithms.pdf",
            "Study notes/Interviews/Interview prep.txt", "Study notes/Revision/Search patterns.md",
            "Projects/SeekOS/src/SearchUtils.java", "Projects/SeekOS/demo/Student.java",
            "Projects/SeekOS/demo/NotesOnly.java");

    static List<Path> install(Path home) throws IOException {
        Path base = Files.createTempDirectory(home, "demo-");
        for (String name : FILES) {
            Path file = base.resolve(name);
            Files.createDirectories(file.getParent());
            try (var in = Demo.class.getResourceAsStream("/desktop/demo/" + name)) {
                if (in == null) throw new IOException("The demo resources are missing.");
                Files.copy(in, file);
            }
        }
        return List.of(base.resolve("Codeforces"), base.resolve("Study notes"), base.resolve("Projects"));
    }
}
