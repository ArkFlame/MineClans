package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import com.arkflame.mineclans.services.UpgradesService.Tier;

public class UpgradesServiceTest {
    private Tier tier() {
        Map<Material, Integer> items = new LinkedHashMap<>();
        items.put(Material.IRON_INGOT, 16);
        items.put(Material.GOLD_INGOT, 4);
        return new Tier(5, 1000, 2, 10, items);
    }

    @Test
    public void bundledDefinitionsParseForEveryUpgrade() throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
                getClass().getResourceAsStream("/upgrades.yml"), StandardCharsets.UTF_8)) {
            YamlConfiguration config = new YamlConfiguration();
            config.load(reader);
            UpgradesService.Definitions definitions = UpgradesService.parse(config, message -> {
            });
            assertTrue(definitions.enabled);
            assertEquals(5, definitions.baseMembers);
            for (UpgradeType type : UpgradeType.values()) {
                List<Map<?, ?>> levels = config.getMapList("upgrades." + type.key() + ".levels");
                assertEquals(2, levels.size());
                assertEquals(2, definitions.tiers.get(type).size());
                for (Map<?, ?> level : levels) {
                    assertEquals(4, passes(UpgradesService.parseTier(level), 0, 0, null, Collections.emptyMap()).size());
                }
            }
        }
    }

    @Test
    public void bundledUpgradeFileCanBeDisabledAsAWhole() throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
                getClass().getResourceAsStream("/upgrades.yml"), StandardCharsets.UTF_8)) {
            YamlConfiguration config = new YamlConfiguration();
            config.load(reader);
            config.set("enabled", false);
            java.util.List<String> warnings = new java.util.ArrayList<>();
            UpgradesService.Definitions definitions = UpgradesService.parse(config, warnings::add);

            assertFalse(definitions.enabled);
            assertTrue("valid bundled levels never warn", warnings.isEmpty());
            assertEquals(2, definitions.tiers.get(UpgradeType.CHEST_PAGES).size());
        }
    }

    @Test
    public void aBrokenLevelTruncatesOnlyThatUpgradeAndWarns() throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
                getClass().getResourceAsStream("/upgrades.yml"), StandardCharsets.UTF_8)) {
            YamlConfiguration config = new YamlConfiguration();
            config.load(reader);
            Map<String, Object> broken = new java.util.LinkedHashMap<>();
            broken.put("value", 1);
            broken.put("requirements", Collections.singletonMap("money", -5));
            java.util.List<Object> levels = new java.util.ArrayList<>(config.getMapList("upgrades.member_cap.levels"));
            levels.set(1, broken);
            config.set("upgrades.member_cap.levels", levels);

            java.util.List<String> warnings = new java.util.ArrayList<>();
            UpgradesService.Definitions definitions = UpgradesService.parse(config, warnings::add);

            assertEquals(1, definitions.tiers.get(UpgradeType.MEMBER_CAP).size());
            assertEquals(2, definitions.tiers.get(UpgradeType.POWER_CAP).size());
            assertEquals(1, warnings.size());
        }
    }

    @Test
    public void passesAtExactThresholds() {
        Map<Material, Integer> owned = new LinkedHashMap<>();
        owned.put(Material.IRON_INGOT, 16);
        owned.put(Material.GOLD_INGOT, 4);
        assertEquals(Arrays.asList(true, true, true, true, true), passes(tier(), 2, 10, 1000.0, owned));
    }

    @Test
    public void reportsEachRequirementIndependently() {
        Map<Material, Integer> owned = new LinkedHashMap<>();
        owned.put(Material.IRON_INGOT, 15);
        owned.put(Material.GOLD_INGOT, 5);
        assertEquals(Arrays.asList(false, true, false, false, true), passes(tier(), 2, 9, 999.0, owned));
        assertEquals(Arrays.asList(true, false, true, false, false),
                passes(tier(), 1, 11, 1001.0, Collections.emptyMap()));
    }

    @Test
    public void requiresVaultOnlyForPaidTiers() {
        Tier free = new Tier(2, 0, 0, 0, Collections.emptyMap());
        assertEquals(Arrays.asList(true, true, true), passes(free, 0, 0, null, Collections.emptyMap()));
        assertEquals(Arrays.asList(false, true, true, true, false),
                passes(tier(), 2, 10, null, Collections.singletonMap(Material.IRON_INGOT, 16)));
    }

    @Test
    public void rejectsNonIncreasingLevelsAndInvalidRequirements() {
        Map<String, Object> decreasing = new java.util.LinkedHashMap<>();
        decreasing.put("value", 2);
        decreasing.put("requirements", Collections.singletonMap("money", 10));
        assertThrows(IllegalArgumentException.class,
                () -> UpgradesService.parseLevel(UpgradeType.MEMBER_CAP, decreasing, 2));

        Map<String, Object> negativeMoney = new java.util.LinkedHashMap<>();
        negativeMoney.put("value", 5);
        negativeMoney.put("requirements", Collections.singletonMap("money", -1));
        assertThrows(IllegalArgumentException.class, () -> UpgradesService.parseTier(negativeMoney));

        Map<String, Object> unknownMaterial = new java.util.LinkedHashMap<>();
        Map<String, Object> requirements = new java.util.LinkedHashMap<>();
        requirements.put("items", Collections.singletonList(
                Collections.singletonMap("material", "NOT_A_MATERIAL")));
        unknownMaterial.put("value", 5);
        unknownMaterial.put("requirements", requirements);
        assertThrows(IllegalArgumentException.class, () -> UpgradesService.parseTier(unknownMaterial));
    }

    @Test
    public void acceptsMissingOptionalRequirementsAsZero() {
        Map<String, Object> minimal = new java.util.LinkedHashMap<>();
        minimal.put("value", 1);
        Tier tier = UpgradesService.parseTier(minimal);
        assertEquals(1, tier.value);
        assertEquals(Arrays.asList(true, true, true), passes(tier, 0, 0, null, Collections.emptyMap()));
    }

    @Test
    public void bundledLevelsRejectNonIncreasingEffects() throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
                getClass().getResourceAsStream("/upgrades.yml"), StandardCharsets.UTF_8)) {
            YamlConfiguration config = new YamlConfiguration();
            config.load(reader);
            Map<String, Object> level = new java.util.LinkedHashMap<>();
            level.put("value", 1);
            level.put("requirements", Collections.emptyMap());
            UpgradesService.parseTier(level);
            level.put("value", 0);
            assertThrows(IllegalArgumentException.class, () -> UpgradesService.parseTier(level));
        }
    }

    @Test
    public void effectClampsToTheLastTierAndIgnoresNegativeLevels() {
        List<Tier> levels = Arrays.asList(new Tier(5, 0, 0, 0, Collections.emptyMap()),
                new Tier(10, 0, 0, 0, Collections.emptyMap()));
        assertEquals(0, UpgradesService.levelEffect(levels, 0));
        assertEquals(5, UpgradesService.levelEffect(levels, 1));
        assertEquals(10, UpgradesService.levelEffect(levels, 2));
        assertEquals(10, UpgradesService.levelEffect(levels, 99));
        assertEquals(0, UpgradesService.levelEffect(levels, -3));
        assertEquals(0, UpgradesService.levelEffect(Collections.emptyList(), 4));
    }

    @Test
    public void nextTierIsNullPastTheMaximumLevel() {
        List<Tier> levels = Arrays.asList(new Tier(5, 0, 0, 0, Collections.emptyMap()),
                new Tier(10, 0, 0, 0, Collections.emptyMap()));
        assertEquals(10, UpgradesService.nextTier(levels, 1).value);
        assertNull(UpgradesService.nextTier(levels, 2));
        assertNull(UpgradesService.nextTier(levels, 50));
        assertNull(UpgradesService.nextTier(Collections.emptyList(), 0));
    }

    @Test
    public void memberCapKeepsTheBaseWhenThereAreNoMemberTiers() {
        assertEquals(5, UpgradesService.memberCap(5, 0));
        assertEquals(10, UpgradesService.memberCap(5, 5));
        assertEquals(Integer.MAX_VALUE, UpgradesService.memberCap(Integer.MAX_VALUE, 10));
        assertEquals(0, UpgradesService.memberCap(-4, -2));
    }

    @Test
    public void formatsWholeMoneyWithoutTrailingZero() {
        assertEquals("1000", UpgradesService.formatMoney(1000.0));
        assertEquals("1000.5", UpgradesService.formatMoney(1000.5));
        assertEquals("0", UpgradesService.formatMoney(0.0));
    }

    private List<Boolean> passes(Tier tier, int members, int kills, Double balance, Map<Material, Integer> items) {
        return UpgradesService.canUpgrade(tier, members, kills, balance, items).stream()
                .map(requirement -> requirement.passed).collect(Collectors.toList());
    }
}
