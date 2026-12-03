package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;

import org.junit.Test;

public class PaginatorTest {
    @Test
    public void pagesPreserveInputOrderAndRejectOverflowingPageNumbers() {
        Paginator<String> pages = new Paginator<>(Arrays.asList("second", "first", "third"), 2);
        assertEquals(Arrays.asList("second", "first"), new ArrayList<>(pages.getPage(1)));
        assertTrue(pages.getPage(Integer.MAX_VALUE).isEmpty());
    }

    @Test
    public void startIndexOfMapsOneBasedPagesToListOffsets() {
        Paginator<String> pages = new Paginator<>(Arrays.asList("a", "b", "c", "d", "e"), 2);
        assertEquals(0, pages.startIndexOf(1));
        assertEquals(2, pages.startIndexOf(2));
        assertEquals(4, pages.startIndexOf(3));
        assertEquals(0, pages.startIndexOf(0));
        assertEquals(0, pages.startIndexOf(-7));
    }
}
