package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class BankLogFeatureTest {
    @Test
    public void pageSizeIsEight() {
        assertEquals(8, BankLogFeature.PAGE_SIZE);
    }

    @Test
    public void totalPagesRoundsUpAndKeepsOnePageForEmptyLog() {
        assertEquals(1, BankLogFeature.totalPages(0));
        assertEquals(1, BankLogFeature.totalPages(1));
        assertEquals(1, BankLogFeature.totalPages(8));
        assertEquals(2, BankLogFeature.totalPages(9));
        assertEquals(2, BankLogFeature.totalPages(16));
        assertEquals(3, BankLogFeature.totalPages(17));
    }

    @Test
    public void offsetsAreZeroBasedRowCountsOfEarlierPages() {
        assertEquals(0, BankLogFeature.offset(1, 3));
        assertEquals(8, BankLogFeature.offset(2, 3));
        assertEquals(16, BankLogFeature.offset(3, 3));
    }

    @Test
    public void requestedPagesAreClampedIntoRange() {
        assertEquals(1, BankLogFeature.clampPage(0, 3));
        assertEquals(1, BankLogFeature.clampPage(-5, 3));
        assertEquals(3, BankLogFeature.clampPage(99, 3));
        assertEquals(16, BankLogFeature.offset(99, 3));
        assertEquals(0, BankLogFeature.offset(50, 1));
    }

    @Test
    public void typedPagesMustBeWholeNumbersOfOneOrMore() {
        assertEquals(2, BankLogFeature.parsePage("2"));
        assertEquals(2, BankLogFeature.parsePage(" 2 "));
        assertEquals(-1, BankLogFeature.parsePage("0"));
        assertEquals(-1, BankLogFeature.parsePage("-3"));
        assertEquals(-1, BankLogFeature.parsePage("two"));
        assertEquals(-1, BankLogFeature.parsePage("1.5"));
    }
}
