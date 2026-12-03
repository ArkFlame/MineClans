package com.arkflame.mineclans.holograms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;
import com.arkflame.mineclans.models.ChunkCoordinate;

public class HologramServiceTest {
    private static final UUID CLAN = new UUID(1L, 1L);
    private static final UUID OTHER = new UUID(2L, 2L);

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
        config.set("max-horizontal-distance", -4.0);
        config.set("max-vertical-distance", Double.NaN);
        config.set("height-offset", Double.POSITIVE_INFINITY);
        config.set("duration-ticks", 0);
        config.set("lines", Arrays.asList("&6{faction}", "a", "b", "c"));

        HologramService.Display display = HologramService.parse(config, Collections.<String>emptyList());

        assertTrue(display.enabled);
        // Negative or non-finite numbers fall back to the bundled defaults instead of breaking placement.
        assertEquals(12.0, display.maxHorizontalDistance, 0);
        assertEquals(6.0, display.maxVerticalDistance, 0);
        assertEquals(1.0, display.heightOffset, 0);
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
        assertTrue(english.toString(), english.get(0).contains("{faction}"));
        assertTrue(spanish.toString(), spanish.get(0).contains("{faction}"));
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
    public void claimMatchesOnlyTheSameOwnerWorldAndChunk() {
        HologramService.Claim claim = new HologramService.Claim(CLAN, "world", 0, -1);

        assertTrue(claim.isChunk(new ChunkCoordinate(CLAN, 0, -1, "world", "local", null)));
        assertFalse("another clan's claim on the same chunk", claim.isChunk(
                new ChunkCoordinate(OTHER, 0, -1, "world", "local", null)));
        assertFalse("same chunk numbers in another world", claim.isChunk(
                new ChunkCoordinate(CLAN, 0, -1, "nether", "local", null)));
        assertFalse("neighbouring chunk", claim.isChunk(new ChunkCoordinate(CLAN, 1, -1, "world", "local", null)));
    }

    private static YamlConfiguration defaults(String name) throws Exception {
        try (java.io.InputStreamReader reader = new java.io.InputStreamReader(
                HologramServiceTest.class.getResourceAsStream("/" + name),
                java.nio.charset.StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }
}
