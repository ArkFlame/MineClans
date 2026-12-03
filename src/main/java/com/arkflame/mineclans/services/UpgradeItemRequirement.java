package com.arkflame.mineclans.services;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/**
 * One item cost of an upgrade tier. Material is always required; name, lore-contains and
 * custom-model-data are optional extra constraints. Matching is pure so it can be unit tested
 * without a server, and every server-version-dependent read goes through {@link Facts#of(ItemStack)}.
 */
public final class UpgradeItemRequirement {
    public final Material material;
    public final int amount;
    /** Exact display name with colour codes removed, or null for any name. */
    public final String name;
    /** Text that must appear in one lore line (colour codes removed, case-insensitive), or null for any lore. */
    public final String loreContains;
    /** Required custom model data, or null for any. Never matches on servers older than 1.14. */
    public final Integer customModelData;

    UpgradeItemRequirement(Material material, int amount, String name, String loreContains, Integer customModelData) {
        this.material = material;
        this.amount = amount;
        this.name = plain(name);
        this.loreContains = plain(loreContains);
        this.customModelData = customModelData;
    }

    /** True when this requirement accepts any item of its material, so it has no extra constraint. */
    boolean isPlainMaterial() {
        return name == null && loreContains == null && customModelData == null;
    }

    boolean matches(Facts item) {
        if (item == null || item.material != material) return false;
        if (name != null && !name.equals(item.name)) return false;
        if (loreContains != null && !item.hasLoreContaining(loreContains)) return false;
        return customModelData == null || customModelData.equals(item.customModelData);
    }

    /** Human readable form used in the upgrade menu, for example {@code DIAMOND named "Clan Gem"}. */
    public String describe() {
        StringBuilder text = new StringBuilder(material.name());
        if (name != null) text.append(" named \"").append(name).append('"');
        if (loreContains != null) text.append(" with lore containing \"").append(loreContains).append('"');
        if (customModelData != null) text.append(" (model ").append(customModelData).append(')');
        return text.toString();
    }

    /** Strips colour codes and turns blank text into "no constraint". */
    static String plain(String text) {
        if (text == null) return null;
        String stripped = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', text)).trim();
        return stripped.isEmpty() ? null : stripped;
    }

    /** Outcome of assigning stacks to requirements: how many items each stack gives up, and which requirements were met. */
    static final class Allocation {
        private final int[] removed;
        private final boolean[] satisfied;

        private Allocation(int[] removed, boolean[] satisfied) {
            this.removed = removed;
            this.satisfied = satisfied;
        }

        int removed(int stackIndex) {
            return removed[stackIndex];
        }

        boolean satisfied(int requirementIndex) {
            return satisfied[requirementIndex];
        }

        boolean complete() {
            for (boolean met : satisfied) {
                if (!met) return false;
            }
            return true;
        }
    }

    /**
     * Assigns stacks to requirements. Constrained requirements (name, lore, model) are served first so
     * a generic entry of the same material cannot consume the stacks a stricter entry needs. The same
     * routine drives both the affordability check and the actual payment, so they always agree.
     */
    static Allocation allocate(List<UpgradeItemRequirement> requirements, List<Facts> stacks) {
        int[] removed = new int[stacks.size()];
        boolean[] satisfied = new boolean[requirements.size()];
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < requirements.size(); i++) order.add(i);
        order.sort(Comparator.comparing((Integer index) -> requirements.get(index).isPlainMaterial()));
        for (int index : order) {
            UpgradeItemRequirement requirement = requirements.get(index);
            int need = requirement.amount;
            for (int stack = 0; stack < stacks.size() && need > 0; stack++) {
                Facts item = stacks.get(stack);
                if (item == null || !requirement.matches(item)) continue;
                int free = item.amount - removed[stack];
                if (free <= 0) continue;
                int take = Math.min(free, need);
                removed[stack] += take;
                need -= take;
            }
            satisfied[index] = need == 0;
        }
        return new Allocation(removed, satisfied);
    }

    /** Snapshot of one inventory stack with the fields matching needs, read once per check. */
    static final class Facts {
        final Material material;
        final int amount;
        final String name;
        private final List<String> lore;
        final Integer customModelData;

        Facts(Material material, int amount, String name, List<String> lore, Integer customModelData) {
            this.material = material;
            this.amount = amount;
            this.name = plain(name);
            List<String> plainLore = new ArrayList<>();
            if (lore != null) {
                for (String line : lore) {
                    if (line != null) plainLore.add(ChatColor.stripColor(line).toLowerCase(Locale.ROOT));
                }
            }
            this.lore = Collections.unmodifiableList(plainLore);
            this.customModelData = customModelData;
        }

        /** Reads a live stack. Only the server-version-safe Bukkit calls are used directly. */
        static Facts of(ItemStack item) {
            ItemMeta meta = item.hasItemMeta() ? item.getItemMeta() : null;
            String name = meta != null && meta.hasDisplayName() ? meta.getDisplayName() : null;
            List<String> lore = meta != null && meta.hasLore() ? meta.getLore() : null;
            return new Facts(item.getType(), item.getAmount(), name, lore, customModelData(meta));
        }

        boolean hasLoreContaining(String text) {
            String needle = text.toLowerCase(Locale.ROOT);
            for (String line : lore) {
                if (line.contains(needle)) return true;
            }
            return false;
        }

        static List<Facts> listOf(ItemStack[] contents) {
            List<Facts> facts = new ArrayList<>(contents.length);
            for (ItemStack item : contents) {
                facts.add(item == null ? null : of(item));
            }
            return facts;
        }
    }

    // Custom model data exists only on 1.14+ APIs, so it is read reflectively and a missing method means "no model".
    private static final Method HAS_CUSTOM_MODEL_DATA = findMethod("hasCustomModelData");
    private static final Method GET_CUSTOM_MODEL_DATA = findMethod("getCustomModelData");

    private static Method findMethod(String name) {
        try {
            return ItemMeta.class.getMethod(name);
        } catch (NoSuchMethodException | RuntimeException error) {
            return null;
        }
    }

    static Integer customModelData(ItemMeta meta) {
        if (meta == null || HAS_CUSTOM_MODEL_DATA == null || GET_CUSTOM_MODEL_DATA == null) return null;
        try {
            if (!Boolean.TRUE.equals(HAS_CUSTOM_MODEL_DATA.invoke(meta))) return null;
            Object value = GET_CUSTOM_MODEL_DATA.invoke(meta);
            return value instanceof Integer ? (Integer) value : null;
        } catch (ReflectiveOperationException | RuntimeException error) {
            return null;
        }
    }
}
