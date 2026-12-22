package dev.seekos.desktop;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import static org.junit.jupiter.api.Assertions.*;

class DesktopStateTest {
    @TempDir Path home;

    @Test void desktopCompilesWithThemeAndLicensedFonts() {
        assertTrue(javafx.application.Application.class.isAssignableFrom(SeekApplication.class));
        for (String asset : new String[]{"SeekOS.svg", "SeekOS.png", "icons.properties", "seekos.css",
                "fonts/inter/Inter_400Regular.ttf", "fonts/inter/Inter_700Bold.ttf", "fonts/inter/OFL.txt",
                "fonts/dm-mono/DMMono_400Regular.ttf", "fonts/dm-mono/OFL.txt"}) {
            assertNotNull(SeekApplication.class.getResource("/desktop/" + asset));
        }
    }

    @Test void detachedPreferencesSurviveRestart() throws Exception {
        var ui = new LocalState();
        ui.light = ui.paused = ui.collapsed = true;
        ui.width = 1280;
        ui.split = .47;
        var data = ui.snapshot();
        ui.light = false;
        LocalState.save(home, data);
        var saved = LocalState.load(home);
        assertTrue(saved.light && saved.paused && saved.collapsed);
        assertEquals(1280, saved.width);
        assertEquals(.47, saved.split);
    }

    @Test void distinctStarsAndRecentItemsSurviveRestartAndFolderRemoval() throws Exception {
        var ui = new LocalState();
        Path a = home.resolve("用户 1/same.java"), b = home.resolve("用户 2/same.java");
        ui.stars.addAll(List.of(a,b));
        ui.opened(a);
        ui.opened(b);
        ui.opened(a);
        LocalState.save(home, ui.snapshot());
        var saved = LocalState.load(home);
        assertEquals(Set.of(a,b), saved.stars);
        assertEquals(List.of(a,b), saved.recent);
        saved.forget(a.getParent());
        assertEquals(Set.of(b), saved.stars);
        assertEquals(List.of(b), saved.recent);
    }

    @Test void boundedHistoryCanBeClearedAndDisabled() throws Exception {
        var ui = new LocalState();
        for (int i = 0; i < 60; i++) {
            ui.opened(home.resolve("f" + i));
            ui.searched("q" + i);
        }
        ui.searched(" q45 ");
        ui.searched("   ");
        assertEquals("q45", ui.history.getFirst());
        assertEquals(20, ui.history.size());
        assertEquals(40, ui.recent.size());
        LocalState.save(home, ui.snapshot());
        assertEquals(ui.history, LocalState.load(home).history);
        ui.recordHistory = false;
        ui.history.clear();
        ui.recent.clear();
        LocalState.save(home, ui.snapshot());
        var reopened = LocalState.load(home);
        reopened.searched("private");
        assertTrue(reopened.history.isEmpty() && reopened.recent.isEmpty());
    }

    @Test void debounceOnlyExecutesLastPendingInput() throws Exception {
        var calls = new AtomicInteger();
        var result = new CompletableFuture<Integer>();
        try (var queue = new Latest("test", Runnable::run)) {
            queue.submit(5000, calls::incrementAndGet, result::complete, result::completeExceptionally);
            queue.submit(0, () -> 100 + calls.incrementAndGet(), result::complete, result::completeExceptionally);
            assertEquals(101, result.get(5, TimeUnit.SECONDS));
            assertEquals(1, calls.get());
        }
    }

    @Test void olderCallbackCannotOverwriteANewerResultOnDelivery() throws Exception {
        var ui = new LinkedBlockingQueue<Runnable>();
        var visible = new ArrayList<String>();
        try (var queue = new Latest("test", ui::add)) {
            queue.submit(0, () -> "old", visible::add, e -> fail(e));
            var old = ui.poll(5, TimeUnit.SECONDS);
            assertNotNull(old);
            queue.submit(0, () -> "latest", visible::add, e -> fail(e));
            var latest = ui.poll(5, TimeUnit.SECONDS);
            assertNotNull(latest);
            latest.run();
            old.run();
            assertEquals(List.of("latest"), visible);
        }
    }

    @Test void shutdownInterruptsRunningWorkAndInvalidatesPendingCallbacks() throws Exception {
        var started = new CountDownLatch(1);
        var stopped = new CountDownLatch(1);
        var delivered = new AtomicBoolean();
        var jobs = new Latest("test", task -> delivered.set(true));
        try (jobs) {
            jobs.submit(0, () -> {
                started.countDown();
                try { return new CountDownLatch(1).await(10, TimeUnit.SECONDS); }
                finally { stopped.countDown(); }
            }, ignored -> {}, e -> fail(e));
            assertTrue(started.await(5, TimeUnit.SECONDS));
        }
        assertTrue(stopped.await(3, TimeUnit.SECONDS));
        jobs.await();
        assertFalse(delivered.get());
    }
}
