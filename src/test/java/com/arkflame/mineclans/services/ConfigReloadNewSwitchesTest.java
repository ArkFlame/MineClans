package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Switches added with the newest feature files must follow {@code /f reload} with no restart. Each one is read
 * through ConfigService on every use, so a reload that re-reads the file is enough. A switch that stopped being
 * re-read would keep its startup value silently; these tests make that a failure.
 */
public class ConfigReloadNewSwitchesTest {
    @Rule
    public TemporaryFolder directory = new TemporaryFolder();

    private ConfigService service;

    @Before
    public void startWithBundledDefaults() throws Exception {
        service = new ConfigService(directory.getRoot(), name -> getClass().getResourceAsStream("/" + name));
    }

    @Test
    public void trustFileIsReReadOnReload() throws Exception {
        assertTrue(service.isEnabled("trust"));
        assertEquals(25, service.getInt("trust", "max-trusted-per-clan", -1));
        write("trust.yml", "enabled: false\nmax-trusted-per-clan: 7\nactions:\n  - build\n");

        assertTrue(service.reload().isEmpty());
        assertFalse(service.isEnabled("trust"));
        assertEquals(7, service.getInt("trust", "max-trusted-per-clan", -1));
    }

    @Test
    public void claimAlertSwitchesAreReReadOnReload() throws Exception {
        assertTrue(service.getBoolean("claim-alerts", "raid-alerts", false));
        assertEquals(60, service.getInt("claim-alerts", "cooldown-seconds", -1));
        write("claim-alerts.yml", "enabled: true\nraid-alerts: false\nintrusion-alerts: true\n"
                + "cooldown-seconds: 5\nmoderators-only: true\n");

        assertTrue(service.reload().isEmpty());
        assertFalse(service.getBoolean("claim-alerts", "raid-alerts", true));
        assertEquals(5, service.getInt("claim-alerts", "cooldown-seconds", -1));
        assertTrue(service.getBoolean("claim-alerts", "moderators-only", false));
    }

    @Test
    public void disbandWindowIsReReadOnReload() throws Exception {
        assertEquals(30, service.getInt("disband-confirm", "window-seconds", -1));
        write("disband-confirm.yml", "enabled: false\nwindow-seconds: 12\n");

        assertTrue(service.reload().isEmpty());
        assertFalse(service.isEnabled("disband-confirm"));
        assertEquals(12, service.getInt("disband-confirm", "window-seconds", -1));
    }

    @Test
    public void protectionSwitchesAreReReadOnReload() throws Exception {
        assertTrue(service.getBoolean("protection", "structure-growth", false));
        assertTrue(service.getBoolean("protection", "projectile-interact", false));
        assertTrue(service.getBoolean("protection", "lectern", false));
        write("protection.yml", "enabled: true\nstructure-growth: false\nprojectile-interact: false\nlectern: false\n");

        assertTrue(service.reload().isEmpty());
        assertFalse(service.getBoolean("protection", "structure-growth", true));
        assertFalse(service.getBoolean("protection", "projectile-interact", true));
        assertFalse(service.getBoolean("protection", "lectern", true));
    }

    @Test
    public void claimFlagSwitchesForVehiclesAndEntitiesAreReReadOnReload() throws Exception {
        assertTrue(service.getBoolean("claim-flags", "protections.vehicles", false));
        assertTrue(service.getBoolean("claim-flags", "protections.entity-placement", false));
        assertTrue(service.getBoolean("claim-flags", "protections.entity-block-change", false));
        File flags = new File(directory.getRoot(), "claim-flags.yml");
        String current = new String(Files.readAllBytes(flags.toPath()), StandardCharsets.UTF_8);
        assertTrue("claim-flags.yml must exist after startup", current.contains("vehicles"));
        write("claim-flags.yml", "protections:\n  vehicles: false\n  entity-placement: false\n"
                + "  entity-block-change: false\n");

        assertTrue(service.reload().isEmpty());
        assertFalse(service.getBoolean("claim-flags", "protections.vehicles", true));
        assertFalse(service.getBoolean("claim-flags", "protections.entity-placement", true));
        assertFalse(service.getBoolean("claim-flags", "protections.entity-block-change", true));
    }

    @Test
    public void noneOfTheseSwitchesNeedARestart() throws Exception {
        write("trust.yml", "enabled: false\n");
        write("protection.yml", "enabled: true\nlectern: false\n");
        service.reload();
        assertTrue("feature switches apply at once, so none may be listed as restart-only",
                service.restartRequired().isEmpty());
    }

    private void write(String name, String yaml) throws Exception {
        Files.write(new File(directory.getRoot(), name).toPath(), yaml.getBytes(StandardCharsets.UTF_8));
    }
}
