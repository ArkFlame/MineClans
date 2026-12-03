package com.arkflame.mineclans.menus;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Material;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.menus.Menu;
import com.arkflame.mineclans.modernlib.menus.items.MenuItem;
import com.arkflame.mineclans.services.UpgradeType;
import com.arkflame.mineclans.services.UpgradesService;
import com.arkflame.mineclans.services.UpgradesService.Requirement;
import com.arkflame.mineclans.services.UpgradesService.Tier;
import com.arkflame.mineclans.utils.InventoryUtil;

public final class UpgradesMenu extends Menu {
    private final UpgradesService service;
    private final Faction faction;

    public UpgradesMenu(UpgradesService service, Faction faction, Player viewer) {
        super("&8MineClans Upgrades", 6);
        this.service = service;
        this.faction = faction;
        Material pane = Material.getMaterial("GRAY_STAINED_GLASS_PANE");
        short data = 0;
        if (pane == null) {
            pane = Material.getMaterial("STAINED_GLASS_PANE");
            data = 7;
        }
        for (int slot = 0; slot < getSize(); slot++) {
            if (slot < 9 || slot >= 45 || slot % 9 == 0 || slot % 9 == 8) {
                setItem(slot, new MenuItem(pane, 1, data, " "));
            }
        }
        render(viewer);
    }

    private void render(Player viewer) {
        boolean leader = service.isLeader(faction, viewer);
        setItem(20, icon(UpgradeType.MEMBER_CAP, viewer, leader));
        setItem(22, icon(UpgradeType.POWER_CAP, viewer, leader));
        setItem(24, icon(UpgradeType.CHEST_PAGES, viewer, leader));
    }

    private MenuItem icon(UpgradeType type, Player viewer, boolean leader) {
        List<String> lore = new ArrayList<>();
        lore.add("&7Level: &f" + faction.getUpgradeLevel(type));
        Tier tier = service.nextTier(faction, type);
        if (tier == null) {
            lore.add("&aMaximum level");
        } else {
            String effect = type == UpgradeType.CHEST_PAGES ? tier.value + " total pages"
                    : "+" + tier.value + (type == UpgradeType.MEMBER_CAP ? " member capacity" : " maximum power");
            lore.add("&7Next effect: &f" + effect);
            for (Requirement requirement : service.canUpgrade(faction, viewer, tier)) {
                lore.add((requirement.passed ? "&a✓ " : "&c✗ ") + requirement.label);
            }
            lore.add(leader ? "&eClick to upgrade" : "&7Only the faction leader can upgrade");
        }
        return new MenuItem(Material.valueOf(type.icon), 1, (short) 0, "&6" + type.title, lore) {
            @Override
            public void onClick(Player player, int slot) {
                if (tier != null) service.upgrade(faction, player, type, tier, () -> {
                    if (player.isOnline() && InventoryUtil.getTopInventory(player).getHolder() == UpgradesMenu.this) {
                        render(player);
                    }
                });
            }
        };
    }
}
