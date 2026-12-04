package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import com.arkflame.mineclans.features.AchievementRewards.Tier;
import com.arkflame.mineclans.utils.AmountParser;

/** Reward money from config: only finite positive amounts that AmountParser accepts are paid; the rest become 0. */
public class AchievementMoneyTest {

    @Test
    public void nonFiniteNegativeAndHugeAmountsAreNotRewards() {
        assertFalse(AmountParser.isRewardAmount(Double.NaN));
        assertFalse(AmountParser.isRewardAmount(Double.POSITIVE_INFINITY));
        assertFalse(AmountParser.isRewardAmount(Double.NEGATIVE_INFINITY));
        assertFalse(AmountParser.isRewardAmount(-5.0));
        assertFalse(AmountParser.isRewardAmount(0.0));
        assertFalse(AmountParser.isRewardAmount(1e300));
    }

    @Test
    public void validAmountsAreRewards() {
        assertTrue(AmountParser.isRewardAmount(500.0));
        assertTrue(AmountParser.isRewardAmount(250.5));
        assertTrue(AmountParser.isRewardAmount(0.25));
    }

    @Test
    public void moneyOfReturnsZeroForInvalidAndTheValueOtherwise() {
        assertEquals(0.0, AchievementRewards.moneyOf("kills:10", Double.NaN), 0.0);
        assertEquals(0.0, AchievementRewards.moneyOf("kills:10", Double.POSITIVE_INFINITY), 0.0);
        assertEquals(0.0, AchievementRewards.moneyOf("kills:10", -1.0), 0.0);
        assertEquals(0.0, AchievementRewards.moneyOf("kills:10", 1e300), 0.0);
        assertEquals(0.0, AchievementRewards.moneyOf("kills:10", 0.0), 0.0);
        assertEquals(250.5, AchievementRewards.moneyOf("kills:10", 250.5), 0.0);
    }

    @Test
    public void parsedTiersNeverCarryNaNOrInfinity() {
        Map<String, Object> nanReward = Collections.<String, Object>singletonMap("money", "NaN");
        Map<String, Object> infReward = Collections.<String, Object>singletonMap("money", "Infinity");
        Map<String, Object> hugeReward = Collections.<String, Object>singletonMap("money", 1e300);
        List<Tier> tiers = AchievementRewards.parseTrack("kills", Arrays.<Object>asList(
                entry(10, nanReward), entry(20, infReward), entry(30, hugeReward)));
        assertEquals(3, tiers.size());
        for (Tier tier : tiers) {
            assertEquals(0.0, tier.money, 0.0);
        }
    }

    private static Map<String, Object> entry(int at, Map<String, Object> reward) {
        Map<String, Object> tier = new java.util.HashMap<>();
        tier.put("at", at);
        tier.put("reward", reward);
        return tier;
    }
}
