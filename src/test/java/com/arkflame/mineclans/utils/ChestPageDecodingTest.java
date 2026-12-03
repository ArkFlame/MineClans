package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.util.Arrays;

import org.junit.Test;

public class ChestPageDecodingTest {
    private static final String[] EMPTY = new String[0];

    @Test
    public void missingOrEmptyDataIsAnEmptyPageNotCorruption() {
        ChestPageDecoding.Result<String[]> missing = ChestPageDecoding.decodeOrEmpty(null, d -> d.split(","), () -> EMPTY);
        assertFalse(missing.isCorrupt());
        assertEquals(0, missing.getValue().length);

        ChestPageDecoding.Result<String[]> blank = ChestPageDecoding.decodeOrEmpty("", d -> d.split(","), () -> EMPTY);
        assertFalse(blank.isCorrupt());
        assertEquals(0, blank.getValue().length);
    }

    @Test
    public void readableDataIsReturnedUnchanged() {
        ChestPageDecoding.Result<String[]> result = ChestPageDecoding.decodeOrEmpty("a,b", d -> d.split(","), () -> EMPTY);
        assertFalse(result.isCorrupt());
        assertEquals(Arrays.asList("a", "b"), Arrays.asList(result.getValue()));
    }

    @Test
    public void checkedDecodeFailureFallsBackToEmptyAndFlagsCorruption() {
        ChestPageDecoding.Result<String[]> result = ChestPageDecoding.decodeOrEmpty("bad", d -> {
            throw new IOException("Unable to decode class type.");
        }, () -> EMPTY);
        assertTrue(result.isCorrupt());
        assertEquals(0, result.getValue().length);
    }

    @Test
    public void uncheckedDecodeFailureFallsBackToEmptyAndFlagsCorruption() {
        // Bad Base64 surfaces as IllegalArgumentException from the decoder.
        ChestPageDecoding.Result<String[]> result = ChestPageDecoding.decodeOrEmpty("!!!", d -> {
            throw new IllegalArgumentException("Illegal base64 character");
        }, () -> EMPTY);
        assertTrue(result.isCorrupt());
        assertEquals(0, result.getValue().length);
    }

    @Test
    public void nullDecodeResultIsTreatedAsCorruption() {
        ChestPageDecoding.Result<String[]> result = ChestPageDecoding.decodeOrEmpty("x", d -> null, () -> EMPTY);
        assertTrue(result.isCorrupt());
        assertEquals(0, result.getValue().length);
    }
}
