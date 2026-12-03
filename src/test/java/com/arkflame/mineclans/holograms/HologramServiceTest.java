package com.arkflame.mineclans.holograms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

public class HologramServiceTest {
    @Test
    public void formatsEveryLineAndReplacesAllStats() {
        assertEquals(Arrays.asList("§6Knights", "§eMembers: 5 Power: -2", "Claims: 7"),
                HologramService.format(Arrays.asList("&6{faction}", "&eMembers: {members} Power: {power}",
                        "Claims: {claims}"), "Knights", "Ada", 5, 5, "-2", "-2", 7, "None"));
    }

    @Test
    public void upgradeSummaryUsesCatalogLabelsInsteadOfEnglishTitles() {
        Map<String, String> text = new HashMap<>();
        text.put("holograms.upgrade-line", "&f%name% &e%level%");
        text.put("holograms.upgrade-separator", " &7| ");
        text.put("holograms.no-upgrades", "Ninguna");
        text.put("holograms.upgrade-names.member_cap", "Capacidad");
        text.put("holograms.upgrade-names.power_cap", "Poder");
        text.put("holograms.upgrade-names.chest_pages", "Cofres");
        text.put("holograms.upgrade-names.home_slots", "Hogares");
        HologramService.Labels labels = HologramService.Labels.of(key -> text.get(key));

        assertEquals("&fCapacidad &e2 &7| &fPoder &e0 &7| &fCofres &e1 &7| &fHogares &e3",
                HologramService.upgradeSummary(labels, type -> {
                    switch (type) {
                        case MEMBER_CAP: return 2;
                        case POWER_CAP: return 0;
                        case CHEST_PAGES: return 1;
                        default: return 3;
                    }
                }));
    }

    @Test
    public void unknownLabelsFallBackToKeysWithoutThrowing() {
        HologramService.Labels labels = HologramService.Labels.of(key -> key);
        assertEquals("holograms.unknown-owner", labels.unknownOwner);
        assertFalse(HologramService.upgradeSummary(labels, type -> 1).isEmpty());
    }

    @Test
    public void defaultLinesComeFromCatalogWhenLinesAreNotConfigured() throws Exception {
        YamlConfiguration config = defaults("holograms.yml");
        config.set("lines", null);
        List<String> catalog = Arrays.asList("&6{faction}", "&ePoder: &f{power}");

        HologramService.Display display = HologramService.parse(config, catalog);

        assertEquals(catalog, display.templates);
    }

    @Test
    public void onlyAcceptsAirMaterialsAcrossBukkitVersions() {
        assertTrue(HologramService.isAir("AIR"));
        assertTrue(HologramService.isAir("CAVE_AIR"));
        assertTrue(HologramService.isAir("VOID_AIR"));
        assertFalse(HologramService.isAir("WATER"));
        assertFalse(HologramService.isAir("TALL_GRASS"));
    }

    @Test
    public void disabledToggleTurnsOffTheBackendAndClaimEnterDisplay() throws Exception {
        YamlConfiguration config = defaults("holograms.yml");
        config.set("enabled", false);
        config.set("show-on-claim-enter", true);

        HologramService.Display display = HologramService.parse(config, Collections.<String>emptyList());

        assertFalse(display.enabled);
        assertFalse(display.showOnClaimEnter);
        assertTrue(display.templates.isEmpty());
    }

    @Test
    public void enabledToggleKeepsConfiguredLinesAndClampsBadNumbers() throws Exception {
        YamlConfiguration config = defaults("holograms.yml");
        config.set("distance", -4.0);
        config.set("duration-ticks", 0);
        config.set("lines", Arrays.asList("&6{faction}", "a", "b", "c"));

        HologramService.Display display = HologramService.parse(config, Collections.<String>emptyList());

        assertTrue(display.enabled);
        assertEquals(2.0, display.distance, 0);
        assertEquals(1, display.durationTicks);
        assertEquals(4, display.templates.size());
    }

    @Test
    public void bundledFileLeavesLinesToTheViewerLanguage() throws Exception {
        YamlConfiguration config = defaults("holograms.yml");

        assertFalse("bundled holograms.yml must not pin English lines", config.contains("lines"));
    }

    @Test
    public void eachViewerGetsTheDefaultLinesOfTheirOwnCatalog() throws Exception {
        Map<String, List<String>> english = new HashMap<>();
        english.put("holograms.default-lines", Arrays.asList("&6{faction}", "&eOwner: {owner}"));
        Map<String, List<String>> spanish = new HashMap<>();
        spanish.put("holograms.default-lines", Arrays.asList("&6{faction}", "&eLíder: {owner}"));

        assertEquals("&eOwner: {owner}", HologramService.linesFor(null, english::get).get(1));
        assertEquals("&eLíder: {owner}", HologramService.linesFor(null, spanish::get).get(1));
        // A viewer whose catalog lacks the key sees nothing rather than another language.
        assertTrue(HologramService.linesFor(null, key -> null).isEmpty());
        // Owner-written lines override every catalog.
        assertEquals(Arrays.asList("custom"), HologramService.linesFor(Arrays.asList("custom"), spanish::get));
    }

    @Test
    public void everyCatalogDefinesTheSameHologramPlaceholders() throws Exception {
        List<String> english = catalogLines("lang/en.yml");
        List<String> spanish = catalogLines("lang/es.yml");

        assertEquals(english.size(), spanish.size());
        for (String template : english) {
            assertTrue(template, template.contains("{faction}"));
        }
        for (String template : spanish) {
            assertTrue(template, template.contains("{faction}"));
        }
        assertEquals(catalogLines("messages.yml"), english);
    }

    private static List<String> catalogLines(String resource) throws Exception {
        try (java.io.InputStreamReader reader = new java.io.InputStreamReader(
                HologramServiceTest.class.getClassLoader().getResourceAsStream(resource), "UTF-8")) {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(reader);
            return yaml.getStringList("holograms.default-lines");
        }
    }

    @Test
    public void placesHologramAtDistanceTowardChunkCentre() {
        // Player at block (5, 5) in chunk (0, 0); centre is (8, 8), so the offset is diagonal.
        double[] target = HologramService.frontOfEye(5.0, 5.0, 0f, 5, 5, 2.5);
        double step = 2.5 / Math.sqrt(2.0);
        assertEquals(5.0 + step, target[0], 1e-9);
        assertEquals(5.0 + step, target[1], 1e-9);
    }

    @Test
    public void placementKeepsExactDistanceForNegativeChunks() {
        // Block -1 lives in chunk -1, whose centre is x = -8.
        double eyeX = -1.5;
        double eyeZ = -1.5;
        double[] target = HologramService.frontOfEye(eyeX, eyeZ, 0f, -1, -1, 2.5);
        double dx = target[0] - eyeX;
        double dz = target[1] - eyeZ;
        assertEquals(2.5, Math.sqrt(dx * dx + dz * dz), 1e-9);
        assertTrue(dx < 0 && dz < 0);
    }

    @Test
    public void standingOnChunkCentreUsesYawNotPitch() {
        // Yaw 0 faces +Z, yaw 90 faces -X (Bukkit convention).
        double[] south = HologramService.frontOfEye(8.0, 8.0, 0f, 8, 8, 2.5);
        assertEquals(8.0, south[0], 1e-9);
        assertEquals(10.5, south[1], 1e-9);
        double[] west = HologramService.frontOfEye(8.0, 8.0, 90f, 8, 8, 2.5);
        assertEquals(5.5, west[0], 1e-9);
        assertEquals(8.0, west[1], 1e-9);
    }

    private static YamlConfiguration defaults(String name) throws Exception {
        try (java.io.InputStreamReader reader = new java.io.InputStreamReader(
                HologramServiceTest.class.getResourceAsStream("/" + name),
                java.nio.charset.StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }
}
