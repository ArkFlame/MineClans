package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

/** Disband ledger format, its owner id, and the audit message catalogs. */
public class AuditLedgerTest {

    private static final List<String> AUDIT_KEYS = Arrays.asList(
            "usage", "no-permission", "empty", "header", "line",
            "disbanded-usage", "disbanded-empty", "disbanded-header");

    @Test
    public void disbandEntryKeepsTheClanNameAndActor() {
        String stored = AuditLogFeature.value("disband", "Ann", "Wolves");
        String[] parts = AuditLogFeature.parse(stored);
        assertEquals("disband", parts[0]);
        assertEquals("Ann", parts[1]);
        assertEquals("Wolves", parts[2]);
    }

    @Test
    public void separatorInClanNameDoesNotBreakTheEntry() {
        String[] parts = AuditLogFeature.parse(AuditLogFeature.value("disband", "Ann", "A|B"));
        assertEquals("A/B", parts[2]);
        assertEquals("Ann", parts[1]);
    }

    @Test
    public void ledgerOwnerIsTheFixedNilId() {
        assertEquals(new UUID(0L, 0L), AuditLogFeature.DISBAND_LEDGER);
        assertEquals("disbanded", AuditLogFeature.DISBANDED);
    }

    @Test
    public void auditCatalogsHaveTheSameKeysInEveryLanguage() throws Exception {
        for (String path : Arrays.asList("lang/en.yml", "lang/es.yml", "messages.yml")) {
            ConfigurationSection audit = load(path).getConfigurationSection("features.audit");
            assertNotNull(path + " must have an audit section", audit);
            for (String key : AUDIT_KEYS) {
                assertTrue(path + " is missing audit." + key, audit.contains(key));
            }
        }
    }

    @Test
    public void pluginDeclaresTheAdminLedgerPermission() throws Exception {
        // Plain text check: Bukkit nests dotted names, and mineclans.admin is itself a permission.
        try (java.io.InputStream in = AuditLedgerTest.class.getClassLoader().getResourceAsStream("plugin.yml")) {
            String text = new java.util.Scanner(in, "UTF-8").useDelimiter("\\A").next();
            assertTrue(text.contains("\n  " + AuditLogFeature.ADMIN_PERMISSION + ":"));
        }
    }

    private static YamlConfiguration load(String path) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
                AuditLedgerTest.class.getClassLoader().getResourceAsStream(path), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }
}
