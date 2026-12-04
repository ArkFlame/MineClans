package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class ClanAchievementRulesTest {

    private static final List<Integer> KILL_TIERS = Arrays.asList(10, 50, 100, 500);

    @Test
    public void everyThresholdAtOrBelowTheValueIsEarnedInAscendingOrder() {
        assertEquals(Arrays.asList(10, 50, 100), ClanAchievementRules.earned(100, KILL_TIERS));
    }

    @Test
    public void aValueExactlyOnAThresholdEarnsIt() {
        assertEquals(Collections.singletonList(10), ClanAchievementRules.earned(10, KILL_TIERS));
    }

    @Test
    public void nothingIsEarnedBelowTheFirstThreshold() {
        assertEquals(Collections.emptyList(), ClanAchievementRules.earned(9, KILL_TIERS));
        assertEquals(Collections.emptyList(), ClanAchievementRules.earned(0, KILL_TIERS));
    }

    @Test
    public void nextIsTheSmallestThresholdAboveTheValue() {
        assertEquals(50, ClanAchievementRules.next(10, KILL_TIERS));
        assertEquals(500, ClanAchievementRules.next(100, KILL_TIERS));
    }

    @Test
    public void nextIsMinusOneOnceEveryTierIsEarned() {
        assertEquals(-1, ClanAchievementRules.next(500, KILL_TIERS));
        assertEquals(-1, ClanAchievementRules.next(9000, KILL_TIERS));
    }

    @Test
    public void parseDropsNonNumbersZeroNegativesAndDuplicatesAndSortsTheRest() {
        List<Integer> tiers = ClanAchievementRules.parse(
                Arrays.asList("50", "abc", 10, -5, 0, 50, "10", 2.5, null, 25));

        assertEquals(Arrays.asList(10, 25, 50), tiers);
    }

    @Test
    public void parseKeepsAtMostTheFirstTenDistinctValuesAfterSorting() {
        List<Integer> raw = Arrays.asList(12, 11, 10, 9, 8, 7, 6, 5, 4, 3, 2, 1);

        List<Integer> tiers = ClanAchievementRules.parse(raw);

        assertEquals(ClanAchievementRules.MAX_TIERS, tiers.size());
        assertEquals(Integer.valueOf(1), tiers.get(0));
        assertEquals(Integer.valueOf(10), tiers.get(9));
    }

    @Test
    public void unsortedConfigStillEarnsAndFindsNextCorrectly() {
        List<Integer> tiers = ClanAchievementRules.parse(Arrays.asList(100, 10, 50));

        assertEquals(Arrays.asList(10, 50), ClanAchievementRules.earned(60, tiers));
        assertEquals(100, ClanAchievementRules.next(60, tiers));
    }

    @Test
    public void emptyOrMissingConfigEarnsNothingAndHasNoNext() {
        assertEquals(Collections.emptyList(), ClanAchievementRules.parse(null));
        assertEquals(Collections.emptyList(), ClanAchievementRules.earned(1000, Collections.emptyList()));
        assertEquals(-1, ClanAchievementRules.next(1000, Collections.emptyList()));
    }
}
