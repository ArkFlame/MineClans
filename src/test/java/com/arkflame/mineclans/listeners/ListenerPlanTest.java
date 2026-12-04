package com.arkflame.mineclans.listeners;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.Test;

/**
 * Characterization of the listener registration order in {@code MineClans.enableListenersStage}. The expected list is
 * the order the plugin registered its listeners before the plan existed; a change to it is a change to enable order.
 */
public class ListenerPlanTest {

    @Test
    public void allSwitchesOnRegistersTheStepsInTheOriginalOrder() {
        assertEquals(Arrays.asList(
                "StructureGrowthGuard", "ProjectileProtectionGuard", "LecternProtectionGuard", "RespawnHome",
                "AutoClaim", "HomesClickTracker", "Extras", "Mute", "AuditEvents", "FriendlyFire", "InventoryClick",
                "PlayerJoin", "PlayerKill", "PlayerMove", "PlayerQuit", "PlaytimeTracker", "PlayerTeleport", "Menu",
                "MenuLifecycle", "Dynmap", "FactionBenefits", "Quest", "Webhook"),
                ListenerPlan.plan(true, true, true));
    }

    @Test
    public void allSwitchesOffDropsOnlyTheConditionalSteps() {
        List<String> plan = ListenerPlan.plan(false, false, false);
        assertEquals(ListenerPlan.ALL.size() - 4, plan.size());
        for (String conditional : new String[] {"AutoClaim", "HomesClickTracker", "Extras", "Dynmap"}) {
            assertFalse(conditional, plan.contains(conditional));
        }
        assertEquals("Webhook", plan.get(plan.size() - 1));
        assertEquals("RespawnHome", plan.get(3));
    }

    @Test
    public void autoClaimSwitchGatesTheHomesClickTrackerWithIt() {
        assertTrue(ListenerPlan.plan(true, false, false).contains("HomesClickTracker"));
        assertFalse(ListenerPlan.plan(false, true, true).contains("HomesClickTracker"));
        assertFalse(ListenerPlan.plan(false, true, true).contains("AutoClaim"));
    }

    @Test
    public void everyCombinationKeepsOrderAndNeverRepeatsAStep() {
        for (int bits = 0; bits < 8; bits++) {
            List<String> plan = ListenerPlan.plan((bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0);
            Set<String> seen = new HashSet<>(plan);
            assertEquals("no duplicate steps for " + bits, plan.size(), seen.size());
            int last = -1;
            for (String step : plan) {
                int at = ListenerPlan.ALL.indexOf(step);
                assertTrue("order broken at " + step, at > last);
                last = at;
            }
        }
    }

    @Test
    public void playtimeTrackerRunsAfterThePlayerEventsItDependsOn() {
        List<String> plan = ListenerPlan.plan(true, true, true);
        assertTrue(plan.indexOf("PlaytimeTracker") > plan.indexOf("PlayerQuit"));
        assertTrue(plan.indexOf("PlaytimeTracker") > plan.indexOf("PlayerJoin"));
    }

    @Test
    public void questRunsBeforeWebhookAndDynmapBeforeBenefits() {
        List<String> plan = ListenerPlan.plan(true, true, true);
        assertTrue(plan.indexOf("Quest") < plan.indexOf("Webhook"));
        assertTrue(plan.indexOf("Dynmap") < plan.indexOf("FactionBenefits"));
    }
}
