package com.arkflame.mineclans.utils;

import java.util.function.Supplier;

/**
 * Decodes a stored chest page, falling back to an empty page when the stored data is unreadable.
 * The fallback never writes anything: callers decide when a page is really saved.
 */
public final class ChestPageDecoding {
    private ChestPageDecoding() {
    }

    @FunctionalInterface
    public interface Decoder<T> {
        T decode(String data) throws Exception;
    }

    public static final class Result<T> {
        private final T value;
        private final boolean corrupt;

        private Result(T value, boolean corrupt) {
            this.value = value;
            this.corrupt = corrupt;
        }

        public T getValue() {
            return value;
        }

        /** True when stored data existed but could not be decoded, so {@link #getValue()} is the empty fallback. */
        public boolean isCorrupt() {
            return corrupt;
        }
    }

    public static <T> Result<T> decodeOrEmpty(String data, Decoder<T> decoder, Supplier<T> empty) {
        if (data == null || data.isEmpty()) return new Result<>(empty.get(), false);
        try {
            T value = decoder.decode(data);
            if (value == null) return new Result<>(empty.get(), true);
            return new Result<>(value, false);
        } catch (Exception error) {
            // Covers IOException, IllegalArgumentException from bad Base64 and any RuntimeException from Bukkit.
            return new Result<>(empty.get(), true);
        }
    }
}
