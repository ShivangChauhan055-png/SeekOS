package dev.seekos.desktop;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/** One running job and at most one pending replacement. Check again at delivery time. */
final class Latest implements AutoCloseable {
    private final ScheduledThreadPoolExecutor worker;
    private final Consumer<Runnable> deliver;
    private final AtomicLong revision = new AtomicLong();
    private Future<?> pending;

    Latest(String name, Consumer<Runnable> deliver) {
        this.deliver = deliver;
        worker = new ScheduledThreadPoolExecutor(1, Thread.ofPlatform().name(name).daemon().factory());
        worker.setRemoveOnCancelPolicy(true);
    }

    synchronized void cancel() {
        revision.incrementAndGet();
        if (pending != null) pending.cancel(true);
    }

    synchronized <T> void submit(int delay, Callable<T> work, Consumer<T> success, Consumer<Exception> failure) {
        cancel();
        long ticket = revision.get();
        pending = worker.schedule(() -> {
            Runnable action;
            try {
                T result = work.call();
                action = () -> success.accept(result);
            } catch (Exception e) { action = () -> failure.accept(e); }
            var complete = action;
            if (revision.get() == ticket) deliver.accept(() -> {
                if (revision.get() == ticket) complete.run();
            });
        }, delay, TimeUnit.MILLISECONDS);
    }

    void await() throws InterruptedException {
        worker.awaitTermination(5, TimeUnit.SECONDS);
    }

    @Override public void close() {
        cancel();
        worker.shutdownNow();
    }
}
