package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

public class ClanBanRulesTest {

    @Test
    public void theBanListIsSortedByNameIgnoringCase() {
        Map<String, String> bans = new LinkedHashMap<>();
        bans.put("u1", "zed");
        bans.put("u2", "Alpha");
        bans.put("u3", "bravo");
        assertEquals(Arrays.asList("Alpha", "bravo", "zed"), ClanBanRules.names(bans));
    }

    @Test
    public void aLegacyBanWithoutANameIsSkipped() {
        Map<String, String> bans = new LinkedHashMap<>();
        bans.put("u1", null);
        bans.put("u2", "Sam");
        assertEquals(Collections.singletonList("Sam"), ClanBanRules.names(bans));
    }

    @Test
    public void pagesHoldTheRightSlice() {
        List<String> names = Arrays.asList("a", "b", "c", "d", "e");
        assertEquals(Arrays.asList("a", "b"), ClanBanRules.page(names, 1, 2));
        assertEquals(Arrays.asList("c", "d"), ClanBanRules.page(names, 2, 2));
        assertEquals(Arrays.asList("e"), ClanBanRules.page(names, 3, 2));
    }

    @Test
    public void pageCountRoundsUpAndIsAtLeastOne() {
        assertEquals(1, ClanBanRules.pageCount(0, 10));
        assertEquals(1, ClanBanRules.pageCount(10, 10));
        assertEquals(2, ClanBanRules.pageCount(11, 10));
    }

    @Test
    public void aRequestedPageIsClampedToTheRange() {
        assertEquals(1, ClanBanRules.clampPage(0, 3));
        assertEquals(3, ClanBanRules.clampPage(9, 3));
        assertEquals(2, ClanBanRules.clampPage(2, 3));
    }

    @Test
    public void unbanCompletionComesOnlyFromTheCachedNames() {
        List<String> cached = Arrays.asList("Sam", "Sally", "Bob");
        assertEquals(Arrays.asList("Sally", "Sam"), ClanBanRules.completions(cached, "sa"));
        assertTrue(ClanBanRules.completions(Collections.<String>emptyList(), "s").isEmpty());
    }
}
