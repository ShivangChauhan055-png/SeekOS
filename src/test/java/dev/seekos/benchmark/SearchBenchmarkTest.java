package dev.seekos.benchmark;

import dev.seekos.storage.SqliteIndexStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class SearchBenchmarkTest {
    @TempDir Path temp;

    @Test void allModesAgreeOnCanonicalPathsAndAnchors() throws Exception {
        Path source = Files.createDirectory(temp.resolve("data")).toRealPath();
        Path db = temp.resolve("bench.sqlite");
        SearchBenchmark.generate(source, 40);
        new SqliteIndexStore(db).refresh(source);
        var bench = new SearchBenchmark(source, db);
        var runs = bench.measure(0, 1);
        var expected = Map.of("graph", 40, "binary search", 2, "item17", 1, "neverpresent", 0);
        assertEquals(20, runs.size());
        for (var t : runs) assertEquals(expected.get(t.query()), t.matches());
        Files.writeString(source.resolve("Notes-17.txt"), "graph\nitem17");
        assertThrows(IllegalStateException.class, () -> bench.measure(0, 1));
    }
}
