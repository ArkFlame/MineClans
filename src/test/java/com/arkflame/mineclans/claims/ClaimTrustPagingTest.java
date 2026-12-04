package com.arkflame.mineclans.claims;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** {@code /f trusted [page]} paging: every name appears on exactly one page and bad page numbers clamp. */
public class ClaimTrustPagingTest {

    @Test
    public void emptyListStillHasOnePage() {
        assertEquals(1, ClaimTrustRules.pageCount(0));
        assertEquals(1, ClaimTrustRules.shownPage(5, 0));
    }

    @Test
    public void pageCountRoundsUpAtThePageSize() {
        assertEquals(1, ClaimTrustRules.pageCount(ClaimTrustRules.PAGE_SIZE));
        assertEquals(2, ClaimTrustRules.pageCount(ClaimTrustRules.PAGE_SIZE + 1));
        assertEquals(3, ClaimTrustRules.pageCount(3 * ClaimTrustRules.PAGE_SIZE));
    }

    @Test
    public void requestedPageIsClampedIntoRange() {
        int total = 2 * ClaimTrustRules.PAGE_SIZE + 1;
        assertEquals(1, ClaimTrustRules.shownPage(0, total));
        assertEquals(1, ClaimTrustRules.shownPage(-4, total));
        assertEquals(3, ClaimTrustRules.shownPage(99, total));
    }

    @Test
    public void everyIndexIsOnExactlyOnePage() {
        int total = 3 * ClaimTrustRules.PAGE_SIZE + 2;
        int[] seen = new int[total];
        for (int page = 1; page <= ClaimTrustRules.pageCount(total); page++) {
            for (int i = ClaimTrustRules.pageStart(page); i < ClaimTrustRules.pageEnd(page, total); i++) {
                seen[i]++;
            }
        }
        for (int count : seen) {
            assertEquals(1, count);
        }
    }
}
