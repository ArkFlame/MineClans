package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.bukkit.Material;
import org.junit.Test;

import com.arkflame.mineclans.services.UpgradesService.Requirement;
import com.arkflame.mineclans.services.UpgradesService.Tier;

public class UpgradeRequirementTextTest {
    private static Tier tier() {
        return new Tier(5, 1000, 2, 10, Arrays.asList(
                new UpgradeItemRequirement(Material.IRON_INGOT, 16, null, null, null)));
    }

    @Test
    public void unmetRequirementsAreNamedInMenuOrder() {
        List<Requirement> requirements = UpgradesService.canUpgrade(tier(), 1, 3, 500.0,
                Collections.emptyList());
        assertEquals(Arrays.asList("Money: 1000", "Members: 2", "Kills: 10", "16 IRON_INGOT"),
                UpgradesService.unmetLabels(requirements, key -> null));
    }

    @Test
    public void metRequirementsAreNotListedAsMissing() {
        Tier noItems = new Tier(5, 1000, 2, 10, Collections.emptyList());
        List<Requirement> requirements = UpgradesService.canUpgrade(noItems, 2, 10, 1000.0,
                Collections.emptyList());
        assertTrue(UpgradesService.unmetLabels(requirements, key -> null).isEmpty());
    }

    @Test
    public void missingVaultIsItsOwnKeyWithTheEnglishNote() {
        List<Requirement> requirements = UpgradesService.canUpgrade(tier(), 2, 10, null,
                Collections.emptyList());
        Requirement money = requirements.get(0);
        assertEquals("money_unavailable", money.key);
        assertEquals("Money: 1000 (Vault unavailable)", money.label);
        assertEquals("1000", money.value);
    }

    @Test
    public void linesAreLocalizedThroughTheCatalogAndFallBackToEnglish() {
        Map<String, String> catalog = new HashMap<>();
        catalog.put("menus.upgrades.label.money", "Dinero: %value%");
        catalog.put("menus.upgrades.label.members", "Miembros: %value%");
        Requirement money = UpgradesService.canUpgrade(tier(), 2, 10, 0.0, Collections.emptyList()).get(0);
        assertEquals("Dinero: 1000", money.localize(catalog::get));

        Requirement kills = UpgradesService.canUpgrade(tier(), 2, 10, 0.0, Collections.emptyList()).get(2);
        // No Spanish line for kills: the English label is shown instead of a raw catalog path.
        assertEquals("Kills: 10", kills.localize(catalog::get));
        // A catalog that echoes the path back (missing key) also falls back.
        assertEquals("Kills: 10", kills.localize(key -> key));
    }
}
