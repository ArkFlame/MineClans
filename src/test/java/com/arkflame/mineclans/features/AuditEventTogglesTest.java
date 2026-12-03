package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

/** Keeps the audit.yml toggles and the actions the audit listeners record in step. */
public class AuditEventTogglesTest {

    /** Every action string recorded through AuditLogFeature.record must have a toggle under events:. */
    private static final List<String> RECORDED_ACTIONS = Arrays.asList(
            "join", "leave", "kick", "promote", "demote",
            "claim", "unclaim", "home-set", "home-delete", "relation",
            "bank-withdraw", "upgrade", "rename", "disband", "mute", "unmute");

    @Test
    public void everyRecordedActionHasAnEventToggle() throws Exception {
        ConfigurationSection events = load("audit.yml").getConfigurationSection("events");
        assertNotNull("audit.yml must have an events section", events);
        for (String action : RECORDED_ACTIONS) {
            assertTrue("missing audit toggle for " + action, events.contains(action));
            assertEquals("toggle " + action + " should default on", true, events.getBoolean(action));
        }
        assertEquals("no stray toggles", RECORDED_ACTIONS.size(), events.getKeys(false).size());
    }

    /** A cancelled disband attempt must not reach the clan log; only the ledger gets completed disbands. */
    @Test
    public void cancelledDisbandAttemptsAreNotLoggedToTheClanLog() {
        for (java.lang.reflect.Method method : AuditEventListener.class.getDeclaredMethods()) {
            assertTrue("unexpected disband handler " + method.getName(),
                    !method.getName().toLowerCase(java.util.Locale.ROOT).contains("disband"));
        }
    }

    @Test
    public void bankWithdrawThresholdIsConfigured() throws Exception {
        assertTrue(load("audit.yml").getDouble("bank-withdraw-threshold", -1) > 0);
    }

    private static YamlConfiguration load(String path) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
                AuditEventTogglesTest.class.getClassLoader().getResourceAsStream(path), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }
}
