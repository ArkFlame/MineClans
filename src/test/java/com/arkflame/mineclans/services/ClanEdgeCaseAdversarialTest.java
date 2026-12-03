package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.UUID;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import com.arkflame.mineclans.claims.ClaimRules;

/** Edge cases for level config, quest and relation config numbers, and the claim overclaim rules. */
public class ClanEdgeCaseAdversarialTest {
    private static YamlConfiguration yaml(String text) {
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(text);
        } catch (Exception error) {
            throw new AssertionError(error);
        }
        return config;
    }

    // ---- money from configuration ----

    @Test
    public void configMoneyDropsNanInfiniteAndNegativeValues() {
        assertEquals(0D, ClanLevelService.finiteNonNegative(Double.NaN), 0);
        assertEquals(0D, ClanLevelService.finiteNonNegative(Double.POSITIVE_INFINITY), 0);
        assertEquals(0D, ClanLevelService.finiteNonNegative(Double.NEGATIVE_INFINITY), 0);
        assertEquals(0D, ClanLevelService.finiteNonNegative(-3), 0);
        assertEquals(0D, ClanLevelService.finiteNonNegative(0), 0);
        assertEquals(250.5, ClanLevelService.finiteNonNegative(250.5), 0);
    }

    // ---- level definitions ----

    @Test
    public void levelDefinitionsSkipBadKeysAndZeroThresholds() {
        String text = "1:\n  required-xp: 100\n  member-bonus: 2\n  upgrade-points: 1\n  money: 50\n"
                + "2:\n  required-xp: 0\n"
                + "0:\n  required-xp: 10\n"
                + "abc:\n  required-xp: 10\n"
                + "3:\n  required-xp: -4\n";
        List<ClanLevelService.LevelDefinition> parsed = ClanLevelService.parseDefinitions(yaml(text));
        assertEquals(1, parsed.size());
        assertEquals(1, parsed.get(0).number);
        assertEquals(50D, parsed.get(0).money, 0);
    }

    @Test
    public void duplicateLevelNumbersDoNotDoubleTheMemberBonus() {
        // "1" and "01" both parse to level 1; keeping both would count the member bonus twice.
        String text = "1:\n  required-xp: 100\n  member-bonus: 3\n"
                + "01:\n  required-xp: 100\n  member-bonus: 3\n";
        assertEquals(1, ClanLevelService.parseDefinitions(yaml(text)).size());
    }

    @Test
    public void infiniteLevelMoneyIsDropped() {
        String text = "2:\n  required-xp: 500\n  money: .inf\n";
        List<ClanLevelService.LevelDefinition> parsed = ClanLevelService.parseDefinitions(yaml(text));
        assertEquals(1, parsed.size());
        assertEquals(0D, parsed.get(0).money, 0);
    }

    @Test
    public void missingLevelsSectionGivesNoDefinitions() {
        assertTrue(ClanLevelService.parseDefinitions(null).isEmpty());
        assertTrue(ClanLevelService.parseDefinitions(yaml("other: 1\n")).isEmpty());
    }

    // ---- relation config numbers ----

    @Test
    public void relationLimitClampsInsteadOfWrapping() {
        assertEquals(Integer.MAX_VALUE, RelationsService.clampLimit(3_000_000_000L));
        assertEquals(Integer.MAX_VALUE, RelationsService.clampLimit(Double.POSITIVE_INFINITY));
        assertEquals(0, RelationsService.clampLimit(-1));
        assertEquals(0, RelationsService.clampLimit(Double.NEGATIVE_INFINITY));
        assertEquals(10, RelationsService.clampLimit(Double.NaN));
        assertEquals(4, RelationsService.clampLimit(4));
    }

    @Test
    public void relationExpiryNeverOverflowsNegative() {
        assertEquals(60_000L, RelationsService.expiryMillis(1));
        assertEquals(60_000L, RelationsService.expiryMillis(0));
        assertEquals(60_000L, RelationsService.expiryMillis(-9));
        assertTrue(RelationsService.expiryMillis(Long.MAX_VALUE) > 0);
        assertTrue(RelationsService.expiryMillis(1L << 50) > 0);
    }

    // ---- claim overclaim rules ----

    @Test
    public void nanPowerIsNeverRaidable() {
        assertFalse(ClaimRules.canOverclaim(Double.NaN, 3, false));
        assertFalse(ClaimRules.canOverclaim(Double.NaN, 3, true));
    }

    @Test
    public void claimsRuleRaidsOnlyBelowHeldChunkCount() {
        assertFalse(ClaimRules.canOverclaim(5, 5, true));
        assertTrue(ClaimRules.canOverclaim(4.99, 5, true));
        assertFalse(ClaimRules.canOverclaim(0, 0, true));
        assertTrue(ClaimRules.canOverclaim(-1, 0, false));
        assertFalse(ClaimRules.canOverclaim(0, 9, false));
    }

    @Test
    public void deathLossIsSanitised() {
        assertEquals(0D, ClaimRules.sanitizedDeathLoss(Double.NaN), 0);
        assertEquals(0D, ClaimRules.sanitizedDeathLoss(Double.POSITIVE_INFINITY), 0);
        assertEquals(0D, ClaimRules.sanitizedDeathLoss(-2), 0);
        assertEquals(1.5D, ClaimRules.sanitizedDeathLoss(1.5), 0);
    }

    @Test
    public void uuidOwnerNullIsNotForeign() {
        assertFalse(ClaimRules.isForeign(UUID.randomUUID(), null));
        assertTrue(ClaimRules.sameOwner(null, null));
    }
}
