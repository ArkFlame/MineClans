package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;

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
            for (UpgradeType type : UpgradeType.values()) {
                List<Map<?, ?>> levels = config.getMapList("upgrades." + type.key() + ".levels");
                assertEquals(2, levels.size());
                for (Map<?, ?> level : levels) {
                    assertEquals(4, passes(UpgradesService.parseTier(level), 0, 0, null, Collections.emptyMap()).size());
                }
            }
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

    private List<Boolean> passes(Tier tier, int members, int kills, Double balance, Map<Material, Integer> items) {
        return UpgradesService.canUpgrade(tier, members, kills, balance, items).stream()
                .map(requirement -> requirement.passed).collect(Collectors.toList());
    }
}
