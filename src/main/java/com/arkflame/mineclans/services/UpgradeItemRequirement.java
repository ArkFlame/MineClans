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
     * Assigns stacks to requirements so as many requirements as possible are met in full. Each requirement
     * needs {@code amount} items from stacks it matches, and a stack gives at most its own amount. A greedy
     * pass can take the only stack a second requirement needs, so this searches instead: requirements are
     * included one at a time, each by augmenting paths in the assignment (an exact b-matching step), and the
     * search backtracks over include/skip choices. Below {@link #EXACT_LIMIT} requirements the search is exact;
     * above it only the first complete include path is followed, which stays polynomial.
     * The same routine drives both the affordability check and the actual payment, so they always agree.
     */
    static Allocation allocate(List<UpgradeItemRequirement> requirements, List<Facts> stacks) {
        return new Matcher(requirements, stacks).run();
    }

    /** Requirement count up to which every include/skip combination is searched. */
    static final int EXACT_LIMIT = 12;

    private static final class Matcher {
        private final int requirementCount;
        private final int stackCount;
        private final int[] need;
        private final boolean[][] compatible;
        private final int[] capacity;
        private final int[] order;
        private final boolean exact;
        private int[][] assigned;
        private int[] free;
        private int[][] bestAssigned;
        private int bestCount = -1;

        Matcher(List<UpgradeItemRequirement> requirements, List<Facts> stacks) {
            requirementCount = requirements.size();
            stackCount = stacks.size();
            need = new int[requirementCount];
            compatible = new boolean[requirementCount][stackCount];
            capacity = new int[stackCount];
            for (int stack = 0; stack < stackCount; stack++) {
                Facts item = stacks.get(stack);
                capacity[stack] = item == null ? 0 : item.amount;
            }
            for (int index = 0; index < requirementCount; index++) {
                UpgradeItemRequirement requirement = requirements.get(index);
                need[index] = requirement.amount;
                for (int stack = 0; stack < stackCount; stack++) {
                    compatible[index][stack] = requirement.matches(stacks.get(stack));
                }
            }
            // Constrained requirements first: they have the fewest options, so the search prunes sooner.
            List<Integer> sorted = new ArrayList<>();
            for (int index = 0; index < requirementCount; index++) sorted.add(index);
            sorted.sort(Comparator.comparing((Integer index) -> requirements.get(index).isPlainMaterial()));
            order = new int[requirementCount];
            for (int index = 0; index < requirementCount; index++) order[index] = sorted.get(index);
            exact = requirementCount <= EXACT_LIMIT;
        }

        Allocation run() {
            assigned = new int[requirementCount][stackCount];
            free = capacity.clone();
            search(0, 0);
            int[] removed = new int[stackCount];
            boolean[] satisfied = new boolean[requirementCount];
            int[][] result = bestAssigned == null ? new int[requirementCount][stackCount] : bestAssigned;
            for (int index = 0; index < requirementCount; index++) {
                int total = 0;
                for (int stack = 0; stack < stackCount; stack++) {
                    total += result[index][stack];
                    removed[stack] += result[index][stack];
                }
                satisfied[index] = total == need[index];
            }
            return new Allocation(removed, satisfied);
        }

        private void search(int position, int count) {
            if (bestCount == requirementCount) return;
            if (count + (requirementCount - position) <= bestCount) return;
            if (position == requirementCount) {
                bestCount = count;
                bestAssigned = copy(assigned);
                return;
            }
            int index = order[position];
            int[][] savedAssigned = copy(assigned);
            int[] savedFree = free.clone();
            if (include(index)) {
                search(position + 1, count + 1);
                if (!exact) return;
            }
            assigned = savedAssigned;
            free = savedFree;
            search(position + 1, count);
        }

        /** Gives requirement {@code index} its full amount, or leaves the assignment as it was. */
        private boolean include(int index) {
            for (int unit = 0; unit < need[index]; unit++) {
                if (!augment(index)) return false;
            }
            return true;
        }

        /**
         * Finds one augmenting path that gives requirement {@code start} one more unit. A path moves units
         * between requirements that are already included, so their totals never change except for {@code start}.
         */
        private boolean augment(int start) {
            int[] stackFrom = new int[requirementCount];
            int[] requirementFor = new int[stackCount];
            boolean[] seenRequirement = new boolean[requirementCount];
            boolean[] seenStack = new boolean[stackCount];
            int[] queue = new int[requirementCount];
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            seenRequirement[start] = true;
            int end = -1;
            reached:
            while (head < tail) {
                int requirement = queue[head++];
                for (int stack = 0; stack < stackCount; stack++) {
                    if (!compatible[requirement][stack] || seenStack[stack]) continue;
                    seenStack[stack] = true;
                    requirementFor[stack] = requirement;
                    if (free[stack] > 0) {
                        end = stack;
                        break reached;
                    }
                    for (int holder = 0; holder < requirementCount; holder++) {
                        if (assigned[holder][stack] > 0 && !seenRequirement[holder]) {
                            seenRequirement[holder] = true;
                            stackFrom[holder] = stack;
                            queue[tail++] = holder;
                        }
                    }
                }
            }
            if (end < 0) return false;
            free[end]--;
            int stack = end;
            while (true) {
                int taker = requirementFor[stack];
                assigned[taker][stack]++;
                if (taker == start) break;
                int released = stackFrom[taker];
                assigned[taker][released]--;
                stack = released;
            }
            return true;
        }

        private static int[][] copy(int[][] matrix) {
            int[][] copy = new int[matrix.length][];
            for (int row = 0; row < matrix.length; row++) copy[row] = matrix[row].clone();
            return copy;
        }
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
