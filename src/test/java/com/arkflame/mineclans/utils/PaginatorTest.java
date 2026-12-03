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
}
