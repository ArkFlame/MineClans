package com.arkflame.mineclans.services;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Fills a menu preview whose value arrives later (for example a Vault balance). Each render gets a new id; a value
 * only lands when it still belongs to the newest render and the menu is still open for the viewer. The value is
 * applied on the viewer's thread through {@code hop}, never on the thread that completed the future.
 */
public final class PreviewGate {
    private final AtomicLong renders = new AtomicLong();

    /** Starts a render and returns its id. Older pending fills become stale. */
    public long beginRender() {
        return renders.incrementAndGet();
    }

    /** True when the id is still the newest render. */
    boolean isCurrent(long renderId) {
        return renderId == renders.get();
    }

    public <T> void fill(long renderId, CompletableFuture<T> value, Consumer<Runnable> hop, BooleanSupplier open,
            BiConsumer<T, Throwable> apply) {
        value.whenComplete((result, error) -> hop.accept(() -> {
            if (isCurrent(renderId) && open.getAsBoolean()) {
                apply.accept(result, error);
            }
        }));
    }
}
