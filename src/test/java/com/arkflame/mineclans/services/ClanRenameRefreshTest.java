package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.Test;

/** Every display or cache that holds a clan name must be refreshed after a rename; each hook is checked with a fake. */
public class ClanRenameRefreshTest {

    /** Records every hook call in order. A hook named in {@code failing} throws, to check the others still run. */
    private static final class FakeHooks implements ClanRenameRefresh.Hooks {
        final List<String> calls = new ArrayList<>();
        final List<String> failing = new ArrayList<>();

        private void call(String name, Object... args) {
            calls.add(name + (args.length == 0 ? "" : ":" + args[0]));
            if (failing.contains(name)) {
                throw new IllegalStateException(name + " broke");
            }
        }

        @Override
        public void claimMarkers(UUID clanId) {
            call("claimMarkers", clanId);
        }

        @Override
        public void holograms(UUID clanId) {
            call("holograms", clanId);
        }

        @Override
        public void leaderboard() {
            call("leaderboard");
        }
    }

    @Test
    public void everyInvalidationHookIsCalledOnceWithTheClan() {
        UUID clan = UUID.randomUUID();
        FakeHooks hooks = new FakeHooks();

        List<String> failures = ClanRenameRefresh.run(clan, "Old", "New", hooks);

        assertEquals(String.join(",", "claimMarkers:" + clan, "holograms:" + clan, "leaderboard"),
                String.join(",", hooks.calls));
        assertTrue("no failures expected: " + failures, failures.isEmpty());
    }

    @Test
    public void aFailingHookDoesNotStopTheOthersAndIsReported() {
        UUID clan = UUID.randomUUID();
        FakeHooks hooks = new FakeHooks();
        hooks.failing.add("claimMarkers");

        List<String> failures = ClanRenameRefresh.run(clan, "Old", "New", hooks);

        assertEquals(3, hooks.calls.size());
        assertEquals(1, failures.size());
        assertTrue(failures.get(0).contains("claimMarkers"));
    }

    @Test
    public void nullClanOrNameIsANoOp() {
        FakeHooks hooks = new FakeHooks();
        assertTrue(ClanRenameRefresh.run(null, "Old", "New", hooks).isEmpty());
        assertTrue(ClanRenameRefresh.run(UUID.randomUUID(), "Old", null, hooks).isEmpty());
        assertTrue(hooks.calls.isEmpty());
    }
}
