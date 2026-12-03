package com.arkflame.mineclans.menus;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Material;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.menus.Menu;
import com.arkflame.mineclans.modernlib.menus.items.MenuItem;
import com.arkflame.mineclans.services.PerkService;

/**
 * Clan perk shop: every perk shows its price, ownership and duration.
 */
public final class PerksMenu extends Menu {
    private final PerkService service;
    private final Faction faction;
    private final Player viewer;

    public PerksMenu(PerkService service, Faction faction, Player viewer) {
        super("&8MineClans Perks", 3);
        this.service = service;
        this.faction = faction;
        this.viewer = viewer;
        render();
    }

    private void render() {
        Material pane = Material.getMaterial("GRAY_STAINED_GLASS_PANE");
        short data = 0;
        if (pane == null) {
            pane = Material.getMaterial("STAINED_GLASS_PANE");
            data = 7;
        }
        for (int slot = 0; slot < getSize(); slot++) {
            setItem(slot, new MenuItem(pane, 1, data, " "));
        }
        int slot = 0;
        for (PerkService.Perk perk : service.perks()) {
            if (slot >= getSize()) {
                break;
            }
            setItem(slot++, icon(perk));
        }
    }

    private MenuItem icon(PerkService.Perk perk) {
        List<String> lore = new ArrayList<>();
        lore.add("&7Price: &f" + perk.price);
        if (service.owns(faction, perk)) {
            lore.add("&aActive for &f" + service.remainingMinutes(faction, perk) + "&a more minutes");
        } else {
            lore.add("&eClick to purchase from the clan bank");
        }
        lore.add("&7Effects apply while inside your own claims.");
        return new MenuItem(perk.material, 1, (short) 0, "&6" + perk.name, lore) {
            @Override
            public void onClick(Player player, int slot) {
                service.purchase(faction, player, perk, () -> {
                    if (player.isOnline() && com.arkflame.mineclans.utils.InventoryUtil.getTopInventory(player)
                            .getHolder() == PerksMenu.this) {
                        render();
                    }
                });
            }
        };
    }
}
