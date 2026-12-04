package com.arkflame.mineclans.hooks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Locale;

import org.junit.Test;

import com.arkflame.mineclans.services.UpgradeType;

/**
 * The allocation-free placeholder helpers must give the same answers as the string code they replaced (PERFORMANCE.md
 * section 18). Each case compares the new helper with the original expression on the same input.
 */
public class FactionPlaceholdersEquivalenceTest {
    private static final String[] NUMBERS = {
        "0", "3", "007", "10", "123456789", "1234567890", "2147483647", "2147483648", "-1", "+3", "", " 3", "3 ",
        "3a", "x", "1_0", "-2147483648",
    };

    private static final String[] SUFFIXES = {
        "member_cap", "Member_Cap", "MEMBER_CAP", "chest_pages", "nope", "", "member", "member_capx",
        "member_cap", "member_cäp", "ı", "KELKS",
    };

    private static long oldLeaderboardPosition(String identifier) {
        try {
            return Integer.parseInt(identifier.substring("leaderboard_".length()));
        } catch (NumberFormatException e) {
            return Long.MIN_VALUE;
        }
    }

    @Test
    public void leaderboardPositionMatchesParseIntForEveryInput() {
        for (String number : NUMBERS) {
            String identifier = "leaderboard_" + number;
            assertEquals("input " + number, oldLeaderboardPosition(identifier),
                    FactionPlaceholders.leaderboardPosition(identifier, "leaderboard_".length()));
        }
    }

    @Test
    public void upgradeTypeAtMatchesTheStringLookupForEverySuffix() {
        for (String suffix : SUFFIXES) {
            String identifier = "upgrade_" + suffix;
            assertEquals("suffix " + suffix, FactionPlaceholders.upgradeType(suffix),
                    FactionPlaceholders.upgradeTypeAt(identifier, "upgrade_".length()));
        }
        for (UpgradeType type : UpgradeType.values()) {
            String lower = type.name().toLowerCase(Locale.ROOT);
            assertEquals(type, FactionPlaceholders.upgradeTypeAt("upgrade_" + lower, "upgrade_".length()));
            assertEquals(type, FactionPlaceholders.upgradeTypeAt("upgrade_" + type.name(), "upgrade_".length()));
        }
        assertNull(FactionPlaceholders.upgradeTypeAt("upgrade_", "upgrade_".length()));
    }

    @Test
    public void resolveKeepsItsAnswersForUpgradeAndLeaderboardKeys() {
        FactionPlaceholders.PlaceholderFacts facts = (FactionPlaceholders.PlaceholderFacts) java.lang.reflect.Proxy
                .newProxyInstance(FactionPlaceholders.PlaceholderFacts.class.getClassLoader(),
                        new Class<?>[] {FactionPlaceholders.PlaceholderFacts.class},
                        (proxy, method, args) -> {
                            if (method.getReturnType() != String.class) {
                                return null;
                            }
                            if (args == null) {
                                return "v";
                            }
                            return method.getName() + ":" + args[0];
                        });
        assertEquals("upgradeLevel:MEMBER_CAP", FactionPlaceholders.resolve("upgrade_member_cap", facts));
        assertEquals("upgradeLevel:MEMBER_CAP", FactionPlaceholders.resolve("upgrade_MEMBER_CAP", facts));
        assertNull(FactionPlaceholders.resolve("upgrade_nope", facts));
        assertEquals("leaderboard:3", FactionPlaceholders.resolve("leaderboard_3", facts));
        assertEquals("leaderboard:-1", FactionPlaceholders.resolve("leaderboard_-1", facts));
        assertEquals(FactionPlaceholders.NONE, FactionPlaceholders.resolve("leaderboard_x", facts));
    }
}
