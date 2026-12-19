package dev.seekos.watch;

import dev.seekos.indexing.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static dev.seekos.indexing.IndexingTask.Operation.*;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(8)
class EventBufferTest {
    @TempDir Path root;
    private final IndexingStats stats = new IndexingStats();

    private EventBuffer ready() throws Exception {
        var buffer = new EventBuffer(List.of(root), new IndexingConfig(2, 2, 10, 1), stats);
        buffer.finished(buffer.take());
        return buffer;
    }

    @Test void duplicateAndRecreatedFileHasOneLatestHint() throws Exception {
        var buffer = ready();
        Path file = root.resolve("a.md");
        for (var operation : List.of(CREATE, MODIFY, MODIFY, DELETE, CREATE)) {
            buffer.change(root, file, operation);
        }
        var batch = buffer.take();
        assertEquals(1, batch.changes().size());
        assertEquals(CREATE, batch.changes().get(file));
        assertEquals(4, stats.snapshot().coalesced());
        buffer.change(root, file, MODIFY);
        assertFalse(batch.current().getAsBoolean());
    }

    @Test void tooManyPathsCollapseToOneReconciliation() throws Exception {
        var buffer = ready();
        for (int i = 0; i < 5; i++) buffer.change(root, root.resolve(i + ".txt"), CREATE);
        assertTrue(buffer.take().full());
        assertTrue(stats.snapshot().backpressure() > 0);
    }

    @Test void overflowInvalidatesInFlightGeneration() throws Exception {
        var buffer = ready();
        buffer.change(root, root.resolve("file.java"), DELETE);
        var batch = buffer.take();
        buffer.rescan(root);
        assertFalse(batch.current().getAsBoolean());
        assertTrue(buffer.take().full());
    }

    @Test void periodicScanIsScheduledEvenWithZeroEvents() throws Exception {
        assertTrue(ready().take().full());
    }

    @Test void missingRegistrationFailsCleanly() throws Exception {
        try (var watcher = new DirectoryWatcher(root.resolve("db"), ready(), stats)) {
            assertThrows(IOException.class, () -> watcher.register(root.resolve("missing")));
        }
    }
}
