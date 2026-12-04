package com.arkflame.mineclans.services;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import com.arkflame.mineclans.services.UpgradeItemRequirement.Facts;
import com.arkflame.mineclans.services.UpgradesService.Requirement;
import com.arkflame.mineclans.services.UpgradesService.Tier;

/**
 * Pure requirement checks for one upgrade tier: money, members, kills and items. Used by the menu preview and by
 * the purchase chain. No Bukkit or database access.
 */
final class UpgradeRequirementCheck {
    private UpgradeRequirementCheck() {
    }

    static List<Requirement> canUpgrade(Tier tier, int members, int kills, Double balance, List<Facts> stacks) {
        return canUpgrade(tier, members, kills, 0, balance, stacks);
    }

    static List<Requirement> canUpgrade(Tier tier, int members, int kills, int tasks, Double balance,
            List<Facts> stacks) {
        List<Requirement> results = new ArrayList<>();
        boolean vaultMissing = tier.money > 0 && balance == null;
        String money = formatMoney(tier.money);
        results.add(new Requirement(vaultMissing ? "money_unavailable" : "money", money,
                "Money: " + money + (vaultMissing ? " (Vault unavailable)" : ""),
                tier.money == 0 || balance != null && balance >= tier.money));
        results.add(new Requirement("members", String.valueOf(tier.members), "Members: " + tier.members,
                members >= tier.members));
        results.add(new Requirement("kills", String.valueOf(tier.kills), "Kills: " + tier.kills, kills >= tier.kills));
        // Shown only when a level sets it, so upgrades without a tasks requirement keep their menu unchanged.
        // Shown as current/required (for example 9/10) so the clan can see how far it is from the tier.
        if (tier.tasks > 0) {
            String progress = tasks + "/" + tier.tasks;
            results.add(new Requirement("tasks", progress, "Tasks: " + progress, tasks >= tier.tasks));
        }
        UpgradeItemRequirement.Allocation allocation = UpgradeItemRequirement.allocate(tier.items, stacks);
        for (int index = 0; index < tier.items.size(); index++) {
            UpgradeItemRequirement item = tier.items.get(index);
            String text = item.amount + " " + item.describe();
            results.add(new Requirement("item", text, text, allocation.satisfied(index)));
        }
        return results;
    }

    /** The player-facing text of each requirement that is not met, in the order the menu shows them. */
    static List<String> unmetLabels(List<Requirement> requirements, Function<String, String> catalog) {
        List<String> labels = new ArrayList<>();
        for (Requirement requirement : requirements) {
            if (!requirement.passed) labels.add(requirement.localize(catalog));
        }
        return labels;
    }

    /** Shows whole amounts without a trailing ".0" (1000.0 becomes 1000, 1000.5 stays). */
    static String formatMoney(double amount) {
        // Past 1e18 a (long) cast saturates, so such amounts keep the plain double form.
        boolean whole = amount == Math.rint(amount) && Math.abs(amount) < 1e18;
        return whole ? String.valueOf((long) amount) : String.valueOf(amount);
    }
}
