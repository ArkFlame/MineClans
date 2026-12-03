package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import com.arkflame.mineclans.services.UpgradeItemRequirement.Facts;
import com.arkflame.mineclans.services.UpgradesService.Funds;
import com.arkflame.mineclans.services.UpgradesService.PaymentSource;
import com.arkflame.mineclans.services.UpgradesService.Tier;

/** Edge cases for the pure upgrade rules: boundary levels, hostile numbers, disabled tracks, missing keys. */
public class UpgradesEdgeCaseAdversarialTest {
    private static final double[] BAD_MONEY = { Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, 0, -1 };

    private static List<Tier> track(int... values) {
        java.util.ArrayList<Tier> tiers = new java.util.ArrayList<>();
        for (int value : values) {
            tiers.add(new Tier(value, 0, 0, 0, Collections.emptyList()));
        }
        return tiers;
    }

    private static YamlConfiguration yaml(String text) {
        YamlConfiguration config = new YamlConfiguration();
        try {
            config.loadFromString(text);
        } catch (Exception error) {
            throw new AssertionError(error);
        }
        return config;
    }

    // ---- levels at and beyond the track boundaries ----

    @Test
    public void levelEffectClampsNegativeZeroAndHugeLevels() {
        List<Tier> levels = track(2, 5);
        assertEquals(0, UpgradesService.levelEffect(levels, -1));
        assertEquals(0, UpgradesService.levelEffect(levels, 0));
        assertEquals(2, UpgradesService.levelEffect(levels, 1));
        assertEquals(5, UpgradesService.levelEffect(levels, 2));
        assertEquals(5, UpgradesService.levelEffect(levels, 3));
        assertEquals(5, UpgradesService.levelEffect(levels, Integer.MAX_VALUE));
        assertEquals(0, UpgradesService.levelEffect(levels, Integer.MIN_VALUE));
    }

    @Test
    public void levelEffectOnEmptyTrackIsZero() {
        assertEquals(0, UpgradesService.levelEffect(Collections.<Tier>emptyList(), 7));
        assertEquals(0, UpgradesService.levelEffect(Collections.<Tier>emptyList(), Integer.MAX_VALUE));
    }

    @Test
    public void nextTierIsNullAtAndPastMaximum() {
        List<Tier> levels = track(2, 5);
        assertSame(levels.get(0), UpgradesService.nextTier(levels, -4));
        assertSame(levels.get(0), UpgradesService.nextTier(levels, 0));
        assertSame(levels.get(1), UpgradesService.nextTier(levels, 1));
        assertNull(UpgradesService.nextTier(levels, 2));
        assertNull(UpgradesService.nextTier(levels, 3));
        assertNull(UpgradesService.nextTier(levels, Integer.MAX_VALUE));
        assertNull(UpgradesService.nextTier(Collections.<Tier>emptyList(), 0));
    }

    @Test
    public void memberCapNeverOverflowsOrGoesNegative() {
        assertEquals(Integer.MAX_VALUE, UpgradesService.memberCap(Integer.MAX_VALUE, Integer.MAX_VALUE));
        assertEquals(Integer.MAX_VALUE, UpgradesService.memberCap(Integer.MAX_VALUE, 1));
        assertEquals(0, UpgradesService.memberCap(-10, 0));
        assertEquals(5, UpgradesService.memberCap(5, -3));
        assertEquals(12, UpgradesService.memberCap(5, 7));
    }

    // ---- money source selection ----

    @Test
    public void nonFiniteOrNonPositivePricesNeverReachAnAccount() {
        for (PaymentSource source : PaymentSource.values()) {
            for (boolean leader : new boolean[] { true, false }) {
                for (double money : BAD_MONEY) {
                    assertEquals(source + " " + money,
                            Funds.NONE, UpgradesService.chooseFunds(source, leader, true, 1e9, money));
                }
            }
        }
    }

    @Test
    public void bankCoversExactlyTheBalance() {
        assertEquals(Funds.BANK, UpgradesService.chooseFunds(PaymentSource.BANK, false, true, 500, 500));
        assertEquals(Funds.NONE, UpgradesService.chooseFunds(PaymentSource.BANK, true, true, 499.99, 500));
        assertEquals(Funds.NONE, UpgradesService.chooseFunds(PaymentSource.BANK, true, false, 1e9, 500));
    }

    @Test
    public void bothSourcesFallBackToWalletOnlyForTheLeader() {
        assertEquals(Funds.WALLET, UpgradesService.chooseFunds(PaymentSource.BOTH, true, true, 10, 500));
        assertEquals(Funds.NONE, UpgradesService.chooseFunds(PaymentSource.BOTH, false, true, 10, 500));
        assertEquals(Funds.BANK, UpgradesService.chooseFunds(PaymentSource.BOTH, false, true, 500, 500));
    }

    @Test
    public void nanBalanceFailsTheMoneyRequirement() {
        Tier tier = new Tier(1, 100, 0, 0, Collections.<UpgradeItemRequirement>emptyList());
        List<UpgradesService.Requirement> results = UpgradesService.canUpgrade(tier, 1, 1, Double.NaN,
                Collections.<Facts>emptyList());
        assertFalse(results.get(0).passed);
    }

    @Test
    public void freeTierPassesWithoutAWallet() {
        Tier tier = new Tier(1, 0, 0, 0, Collections.<UpgradeItemRequirement>emptyList());
        List<UpgradesService.Requirement> results = UpgradesService.canUpgrade(tier, 0, 0, null,
                Collections.<Facts>emptyList());
        for (UpgradesService.Requirement requirement : results) {
            assertTrue(requirement.label, requirement.passed);
        }
    }

    @Test
    public void formatMoneyKeepsHugeAmountsOutOfTheLongCast() {
        assertEquals("1000", UpgradesService.formatMoney(1000));
        assertEquals("1000.5", UpgradesService.formatMoney(1000.5));
        // (long) 1e20 saturates to Long.MAX_VALUE, which would print a wrong price.
        assertFalse(String.valueOf(Long.MAX_VALUE).equals(UpgradesService.formatMoney(1e20)));
    }

    // ---- configuration parsing ----

    @Test
    public void parseRejectsOverflowingAndFractionalIntegers() {
        String text = "upgrades:\n  member_cap:\n    levels:\n"
                + "      - value: 2147483648\n        requirements: {}\n";
        UpgradesService.Definitions definitions = UpgradesService.parse(yaml(text), message -> {
        });
        assertEquals(0, definitions.tiers.get(UpgradeType.MEMBER_CAP).size());

        String fractional = "upgrades:\n  member_cap:\n    levels:\n"
                + "      - value: 2.5\n        requirements: {}\n";
        assertEquals(0, UpgradesService.parse(yaml(fractional), message -> {
        }).tiers.get(UpgradeType.MEMBER_CAP).size());
    }

    @Test
    public void parseRejectsInfiniteAndNegativeMoneyButKeepsTheValidLevel() {
        String text = "upgrades:\n  member_cap:\n    levels:\n"
                + "      - value: 1\n        requirements:\n          money: 100\n"
                + "      - value: 2\n        requirements:\n          money: .inf\n";
        List<String> warnings = new java.util.ArrayList<>();
        UpgradesService.Definitions definitions = UpgradesService.parse(yaml(text), warnings::add);
        assertEquals(1, definitions.tiers.get(UpgradeType.MEMBER_CAP).size());
        assertEquals(1, warnings.size());

        String negative = "upgrades:\n  member_cap:\n    levels:\n"
                + "      - value: 1\n        requirements:\n          money: -5\n";
        assertEquals(0, UpgradesService.parse(yaml(negative), message -> {
        }).tiers.get(UpgradeType.MEMBER_CAP).size());
    }

    @Test
    public void missingTrackAndMissingRequirementsAreHarmless() {
        String text = "enabled: false\n";
        UpgradesService.Definitions definitions = UpgradesService.parse(yaml(text), message -> {
        });
        assertFalse(definitions.enabled);
        assertEquals(5, definitions.baseMembers);
        assertEquals(0, definitions.tiers.get(UpgradeType.POWER_CAP).size());
        assertEquals(PaymentSource.PLAYER, definitions.paymentSource);
    }

    @Test
    public void baseMembersIsAtLeastOne() {
        assertEquals(1, UpgradesService.parse(yaml("base_member_cap: -4\n"), message -> {
        }).baseMembers);
        assertEquals(1, UpgradesService.parse(yaml("base_member_cap: 0\n"), message -> {
        }).baseMembers);
    }

    @Test
    public void unknownPaymentSourceFallsBackToPlayerWithWarning() {
        List<String> warnings = new java.util.ArrayList<>();
        UpgradesService.Definitions definitions = UpgradesService.parse(yaml("payment-source: whatever\n"),
                warnings::add);
        assertEquals(PaymentSource.PLAYER, definitions.paymentSource);
        assertEquals(1, warnings.size());
        assertTrue(Arrays.asList(PaymentSource.values()).contains(definitions.paymentSource));
    }
}
