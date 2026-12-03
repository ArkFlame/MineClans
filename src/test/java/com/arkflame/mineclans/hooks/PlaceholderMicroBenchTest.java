package com.arkflame.mineclans.hooks;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.util.function.IntToLongFunction;

import org.junit.Test;

import com.arkflame.mineclans.hooks.FactionPlaceholders.PlaceholderFacts;
import com.arkflame.mineclans.perf.MicroBench;

/**
 * Placeholder name resolution, the per-request cost behind scoreboards and chat formats. The facts source is a
 * constant-answer proxy, so the measured cost is the resolver's own name routing and upgrade-name lookup.
 */
public class PlaceholderMicroBenchTest {
    private static final String[] IDENTIFIERS = {
        "power", "name", "online", "leaderboard_3", "upgrade_member_cap", "upgrade_chest_pages", "unknown_thing",
    };

    private static PlaceholderFacts constantFacts() {
        return (PlaceholderFacts) Proxy.newProxyInstance(
                PlaceholderFacts.class.getClassLoader(),
                new Class<?>[] {PlaceholderFacts.class},
                (proxy, method, args) -> method.getReturnType() == String.class ? "v" : null);
    }

    @Test
    public void resolutionIsConstantPerRequestAndWithinCeiling() {
        PlaceholderFacts facts = constantFacts();
        assertEquals("v", FactionPlaceholders.resolve("power", facts));
        assertEquals("v", FactionPlaceholders.resolve("upgrade_member_cap", facts));
        assertNull(FactionPlaceholders.resolve("unknown_thing", facts));

        IntToLongFunction resolve = i -> {
            String value = FactionPlaceholders.resolve(IDENTIFIERS[i % IDENTIFIERS.length], facts);
            return value == null ? 0L : value.length();
        };
        long elapsed = MicroBench.timeNanos(resolve);
        assertTrue("100k placeholder resolutions took " + elapsed + " ns",
                elapsed < MicroBench.CEILING_NANOS);
    }

    @Test
    public void upgradeNameLookupIsAnIndexedHitNotAnEnumScan() {
        IntToLongFunction upgrade = i -> FactionPlaceholders.upgradeType(i % 2 == 0 ? "member_cap" : "nope") == null
                ? 0L : 1L;
        long elapsed = MicroBench.timeNanos(upgrade);
        assertTrue("100k upgrade-name lookups took " + elapsed + " ns", elapsed < MicroBench.CEILING_NANOS);
        assertEquals(com.arkflame.mineclans.services.UpgradeType.MEMBER_CAP,
                FactionPlaceholders.upgradeType("Member_Cap"));
    }
}
