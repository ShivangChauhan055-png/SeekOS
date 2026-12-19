package dev.seekos.indexing;

import dev.seekos.indexing.IndexingTask.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(15)
class FilePipelineTest {
    private Iterator<IndexingTask> tasks(int count) {
        return IntStream.range(0, count).mapToObj(i -> new IndexingTask(Path.of("root"),
                Path.of("root", i + ".txt"), Operation.REINDEX, 1, null)).iterator();
    }

    @Test void twoWorkersMustEnterTogetherAndBothFinish() throws Exception {
        var stats = new IndexingStats();
        var entered = new CountDownLatch(2);
        var names = ConcurrentHashMap.<String>newKeySet();
        try (var pipeline = new FilePipeline(new IndexingConfig(2, 4, 40, 30), stats, task -> {
            names.add(Thread.currentThread().getName());
            entered.countDown();
            try {
                if (!entered.await(5, TimeUnit.SECONDS)) throw new IllegalStateException();
            } catch (InterruptedException e) {
                throw new CancellationException();
            }
            return task.empty(Status.NEW);
        })) {
            pipeline.run(tasks(10), result -> assertEquals(Status.NEW, result.status()));
            assertEquals(2, names.size());
            assertEquals(2, stats.snapshot().peakWorkers());
            assertEquals(10, stats.snapshot().completed());
        }
    }

    @Test void oneSlotQueuesDeliverEveryJobExactlyOnceAndRecoverFromWorkerException() throws Exception {
        var stats = new IndexingStats();
        var ids = new HashSet<Path>();
        var first = new AtomicInteger();
        try (var pipeline = new FilePipeline(new IndexingConfig(1, 1, 10, 20), stats, task -> {
            if (first.incrementAndGet() == 1) throw new IllegalStateException("synthetic");
            return task.empty(Status.NEW);
        })) {
            pipeline.run(tasks(1000), result -> assertTrue(ids.add(result.task().file())));
            assertEquals(1000, ids.size());
            assertEquals(1, stats.snapshot().peakWorkers());
            assertEquals(999, stats.snapshot().completed());
            assertEquals(1, stats.snapshot().failed());
            assertTrue(stats.snapshot().backpressure() > 0);
            assertEquals(0, stats.snapshot().queued());
        }
    }

    @Test void badConfigurationCannotAllocateUnboundedQueues() {
        assertTrue(IndexingConfig.defaults().threads() <= 4);
        assertThrows(IllegalArgumentException.class, () -> new IndexingConfig(0, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new IndexingConfig(17, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> new IndexingConfig(1, 4097, 1, 1));
    }
}
