package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.bukkit.Material;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.Test;

import com.arkflame.mineclans.services.UpgradeItemRequirement.Facts;

public class UpgradeItemRequirementTest {
    private static final List<String> NO_LORE = Collections.emptyList();

    private static UpgradeItemRequirement plain(Material material, int amount) {
        return new UpgradeItemRequirement(material, amount, null, null, null);
    }

    @Test
    public void materialOnlyRequirementAcceptsAnyStackOfThatMaterial() {
        UpgradeItemRequirement iron = plain(Material.IRON_INGOT, 4);
        assertTrue(iron.matches(new Facts(Material.IRON_INGOT, 1, "Anything", Arrays.asList("lore"), 7)));
        assertFalse(iron.matches(new Facts(Material.GOLD_INGOT, 64, null, NO_LORE, null)));
        assertFalse(iron.matches(null));
    }

    @Test
    public void nameMatchesTheDisplayNameExactlyIgnoringColourCodes() {
        UpgradeItemRequirement named = new UpgradeItemRequirement(Material.DIAMOND, 1, "&6Clan Gem", null, null);
        assertEquals("Clan Gem", named.name);
        assertTrue(named.matches(new Facts(Material.DIAMOND, 1, "§aClan Gem", NO_LORE, null)));
        assertFalse(named.matches(new Facts(Material.DIAMOND, 1, "Clan Gem 2", NO_LORE, null)));
        assertFalse(named.matches(new Facts(Material.DIAMOND, 1, null, NO_LORE, null)));
    }

    @Test
    public void loreContainsIsCaseInsensitiveAndCountsAnyLine() {
        UpgradeItemRequirement lore = new UpgradeItemRequirement(Material.EMERALD, 1, null, "&eCLAN", null);
        assertTrue(lore.matches(new Facts(Material.EMERALD, 1, null,
                Arrays.asList("§7Plain line", "§eClan property"), null)));
        assertFalse(lore.matches(new Facts(Material.EMERALD, 1, null, Arrays.asList("Other"), null)));
        assertFalse(lore.matches(new Facts(Material.EMERALD, 1, null, NO_LORE, null)));
    }

    @Test
    public void customModelDataMustMatchExactly() {
        UpgradeItemRequirement model = new UpgradeItemRequirement(Material.PAPER, 2, null, null, 1001);
        assertTrue(model.matches(new Facts(Material.PAPER, 2, null, NO_LORE, 1001)));
        assertFalse(model.matches(new Facts(Material.PAPER, 2, null, NO_LORE, 1002)));
        assertFalse("legacy items carry no model and never satisfy a model requirement",
                model.matches(new Facts(Material.PAPER, 2, null, NO_LORE, null)));
    }

    @Test
    public void constrainedEntriesAreServedBeforeGenericOnesOfTheSameMaterial() {
        List<UpgradeItemRequirement> requirements = Arrays.asList(
                plain(Material.IRON_INGOT, 4),
                new UpgradeItemRequirement(Material.IRON_INGOT, 4, "Clan", null, null));
        List<Facts> stacks = Arrays.asList(
                new Facts(Material.IRON_INGOT, 4, "Clan", NO_LORE, null),
                new Facts(Material.IRON_INGOT, 4, null, NO_LORE, null));

        UpgradeItemRequirement.Allocation allocation = UpgradeItemRequirement.allocate(requirements, stacks);

        assertTrue(allocation.complete());
        assertEquals(4, allocation.removed(0));
        assertEquals(4, allocation.removed(1));
    }

    @Test
    public void unmetRequirementsAreReportedAndTakeNothing() {
        List<UpgradeItemRequirement> requirements = Collections.singletonList(
                new UpgradeItemRequirement(Material.DIAMOND, 2, "Clan Gem", null, null));
        List<Facts> stacks = Collections.singletonList(new Facts(Material.DIAMOND, 5, null, NO_LORE, null));

        UpgradeItemRequirement.Allocation allocation = UpgradeItemRequirement.allocate(requirements, stacks);

        assertFalse(allocation.complete());
        assertFalse(allocation.satisfied(0));
        assertEquals(0, allocation.removed(0));
    }

    @Test
    public void describeNamesEveryConstraint() {
        UpgradeItemRequirement full = new UpgradeItemRequirement(Material.DIAMOND, 1, "Clan Gem", "rare", 3);
        assertEquals("DIAMOND named \"Clan Gem\" with lore containing \"rare\" (model 3)", full.describe());
        assertEquals("GOLD_INGOT", plain(Material.GOLD_INGOT, 1).describe());
    }

    @Test
    public void blankOptionalTextMeansNoConstraint() {
        UpgradeItemRequirement blank = new UpgradeItemRequirement(Material.STONE, 1, "  ", "", null);
        assertNull(blank.name);
        assertNull(blank.loreContains);
        assertTrue(blank.matches(new Facts(Material.STONE, 1, null, NO_LORE, null)));
    }

    @Test
    public void parsesOptionalKeysFromUpgradesYml() {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("material", "DIAMOND");
        item.put("amount", 2);
        item.put("name", "&bGem");
        item.put("lore-contains", "rare");
        item.put("custom-model-data", 3);
        Map<String, Object> level = new LinkedHashMap<>();
        level.put("value", 1);
        level.put("requirements", Collections.singletonMap("items", Collections.singletonList(item)));

        UpgradesService.Tier tier = UpgradesService.parseTier(level);

        assertEquals(1, tier.value);
        assertEquals(Arrays.asList(true, true, true, true),
                UpgradesService.canUpgrade(tier, 0, 0, null, Collections.singletonList(
                        new Facts(Material.DIAMOND, 2, "Gem", Arrays.asList("a rare find"), 3)))
                        .stream().map(r -> r.passed).collect(Collectors.toList()));
    }

    @Test
    public void legacyEntriesWithOnlyMaterialAndAmountStillParse() {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("material", "IRON_INGOT");
        item.put("amount", 16);
        Map<String, Object> level = new LinkedHashMap<>();
        level.put("value", 5);
        level.put("requirements", Collections.singletonMap("items", Collections.singletonList(item)));

        UpgradesService.Tier tier = UpgradesService.parseTier(level);
        assertEquals("16 IRON_INGOT", UpgradesService.canUpgrade(tier, 0, 0, null, Collections.emptyList())
                .get(3).label);
    }

    @Test
    public void invalidCustomModelDataIsRejected() {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("material", "PAPER");
        item.put("amount", 1);
        item.put("custom-model-data", -4);
        Map<String, Object> level = new LinkedHashMap<>();
        level.put("value", 1);
        level.put("requirements", Collections.singletonMap("items", Collections.singletonList(item)));
        assertThrows(IllegalArgumentException.class, () -> UpgradesService.parseTier(level));
    }

    @Test
    public void customModelDataReadsThroughReflectionOnlyWhenTheServerHasIt() {
        assertNull("no meta means no model", UpgradeItemRequirement.customModelData(null));
        ItemMeta withModel = metaWithModel(true, 42);
        assertEquals(Integer.valueOf(42), UpgradeItemRequirement.customModelData(withModel));
        ItemMeta withoutModel = metaWithModel(false, 42);
        assertNull(UpgradeItemRequirement.customModelData(withoutModel));
    }

    @Test
    public void overlappingRequirementsGetAnOptimalAssignmentWhereGreedyFails() {
        // Greedy gives stack 0 to the first lore requirement, which leaves the second one with nothing.
        // The optimal split is stack 1 for "x" and stack 0 for "y".
        List<UpgradeItemRequirement> requirements = Arrays.asList(
                new UpgradeItemRequirement(Material.IRON_INGOT, 4, null, "x", null),
                new UpgradeItemRequirement(Material.IRON_INGOT, 4, null, "y", null));
        List<Facts> stacks = Arrays.asList(
                new Facts(Material.IRON_INGOT, 4, null, Arrays.asList("x", "y"), null),
                new Facts(Material.IRON_INGOT, 4, null, Arrays.asList("x"), null));

        UpgradeItemRequirement.Allocation allocation = UpgradeItemRequirement.allocate(requirements, stacks);

        assertTrue(allocation.complete());
        assertEquals(4, allocation.removed(0));
        assertEquals(4, allocation.removed(1));
    }

    @Test
    public void overlappingRequirementsReuseRoutedUnitsAcrossThreeStacks() {
        // Each requirement can use two of three 3-item stacks. A full assignment exists (A-s0, B-s2, C-s1), and
        // all three requirements must be met, so every requirement's share is checked.
        List<UpgradeItemRequirement> requirements = Arrays.asList(
                new UpgradeItemRequirement(Material.GOLD_INGOT, 3, null, "a", null),
                new UpgradeItemRequirement(Material.GOLD_INGOT, 3, null, "b", null),
                new UpgradeItemRequirement(Material.GOLD_INGOT, 3, null, "c", null));
        List<Facts> stacks = Arrays.asList(
                new Facts(Material.GOLD_INGOT, 3, null, Arrays.asList("a", "b"), null),
                new Facts(Material.GOLD_INGOT, 3, null, Arrays.asList("a", "c"), null),
                new Facts(Material.GOLD_INGOT, 3, null, Arrays.asList("b", "c"), null));

        UpgradeItemRequirement.Allocation allocation = UpgradeItemRequirement.allocate(requirements, stacks);

        assertTrue(allocation.complete());
        assertEquals(9, allocation.removed(0) + allocation.removed(1) + allocation.removed(2));
    }

    @Test
    public void whenNotAllRequirementsCanBeMetTheMostAreMetAndTheRestTakeNothing() {
        // Both requirements need the only two diamonds' worth of stacks; only one of them can be paid.
        List<UpgradeItemRequirement> requirements = Arrays.asList(
                new UpgradeItemRequirement(Material.DIAMOND, 2, null, "x", null),
                new UpgradeItemRequirement(Material.DIAMOND, 2, null, "y", null));
        List<Facts> stacks = Collections.singletonList(
                new Facts(Material.DIAMOND, 2, null, Arrays.asList("x", "y"), null));

        UpgradeItemRequirement.Allocation allocation = UpgradeItemRequirement.allocate(requirements, stacks);

        assertFalse(allocation.complete());
        assertTrue(allocation.satisfied(0) ^ allocation.satisfied(1));
        assertEquals(2, allocation.removed(0));
    }

    private static ItemMeta metaWithModel(boolean present, int value) {
        return (ItemMeta) Proxy.newProxyInstance(ItemMeta.class.getClassLoader(), new Class<?>[] {ItemMeta.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "hasCustomModelData": return present;
                        case "getCustomModelData": return value;
                        default: throw new UnsupportedOperationException(method.getName());
                    }
                });
    }
}
