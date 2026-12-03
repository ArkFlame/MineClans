package com.arkflame.mineclans.managers;

import static org.junit.Assert.assertEquals;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;

import com.arkflame.mineclans.providers.DatabaseExecutor;

/**
 * The preload guards (pending name and pending id sets) must be released when the database pool refuses the task,
 * either by throwing synchronously or by failing the future without running the body (a queued job dropped at
 * shutdown). Otherwise that name or id is never preloaded again until restart.
 */
public class PreloadGuardReleaseTest {

    /** Executor fake that counts submissions and refuses each one in the chosen way. */
    private static final class RefusingExecutor extends DatabaseExecutor {
        final AtomicInteger submissions = new AtomicInteger();
        private final boolean throwSynchronously;

        RefusingExecutor(boolean throwSynchronously) {
            this.throwSynchronously = throwSynchronously;
        }

        @Override
        public CompletableFuture<Void> run(CheckedRunnable runnable) {
            submissions.incrementAndGet();
            if (throwSynchronously) {
                throw new RejectedExecutionException("database executor shutting down");
            }
            // Dropped at shutdown: the body never runs and the future fails.
            CompletableFuture<Void> dropped = new CompletableFuture<>();
            dropped.completeExceptionally(new RejectedExecutionException("dropped at shutdown"));
            return dropped;
        }
    }

    private static void preloadPlayerQuietly(FactionPlayerManager manager, UUID id) {
        try {
            manager.preloadPlayerAsync(id);
        } catch (RuntimeException refused) {
            // Best-effort preload: a refusal must not reach the event listener, but it is not the assertion here.
        }
    }

    private static void preloadFactionQuietly(FactionManager manager, String name) {
        try {
            manager.preloadFactionAsync(name);
        } catch (RuntimeException refused) {
            // Same as above.
        }
    }

    @Test
    public void playerPreloadRefusedSynchronouslyIsRetried() {
        RefusingExecutor executor = new RefusingExecutor(true);
        FactionPlayerManager manager = new FactionPlayerManager(executor, () -> false);
        UUID id = UUID.randomUUID();

        preloadPlayerQuietly(manager, id);
        preloadPlayerQuietly(manager, id);

        assertEquals("a refused player preload must release its pending id", 2, executor.submissions.get());
    }

    @Test
    public void factionPreloadByNameRefusedSynchronouslyIsRetried() {
        RefusingExecutor executor = new RefusingExecutor(true);
        FactionManager manager = new FactionManager(executor, () -> false);

        preloadFactionQuietly(manager, "Alpha");
        preloadFactionQuietly(manager, "Alpha");

        assertEquals("a refused name preload must release its pending name", 2, executor.submissions.get());
    }

    @Test
    public void factionPreloadByNameDroppedAtShutdownIsRetried() {
        RefusingExecutor executor = new RefusingExecutor(false);
        FactionManager manager = new FactionManager(executor, () -> false);

        preloadFactionQuietly(manager, "Alpha");
        preloadFactionQuietly(manager, "Alpha");

        assertEquals("a dropped name preload never runs its finally, so the guard must be released anyway",
                2, executor.submissions.get());
    }

    @Test
    public void factionPreloadByIdDroppedAtShutdownIsRetried() {
        RefusingExecutor executor = new RefusingExecutor(false);
        FactionManager manager = new FactionManager(executor, () -> false);
        UUID id = UUID.randomUUID();

        manager.preloadFactionAsync(id);
        manager.preloadFactionAsync(id);

        assertEquals("a dropped id preload must release its pending id", 2, executor.submissions.get());
    }
}
