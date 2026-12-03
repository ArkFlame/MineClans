package com.arkflame.mineclans.menus;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Material;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.menus.Menu;
import com.arkflame.mineclans.modernlib.menus.items.MenuItem;
import com.arkflame.mineclans.services.UpgradeType;
import com.arkflame.mineclans.services.UpgradesService;
import com.arkflame.mineclans.services.UpgradesService.Requirement;
import com.arkflame.mineclans.services.UpgradesService.Tier;
import com.arkflame.mineclans.utils.InventoryUtil;

public final class UpgradesMenu extends Menu {
    private static final String BASE_PATH = "menus.upgrades.";

    private final UpgradesService service;
    private final Faction faction;
    private final MenuConfig config;
    private final Player viewer;

    public UpgradesMenu(UpgradesService service, Faction faction, Player viewer) {
        super(title(viewer, faction), MenuConfig.load(MineClans.getInstance(), "upgrades").rows(5));
        this.service = service;
        this.faction = faction;
        this.viewer = viewer;
        this.config = MenuConfig.load(MineClans.getInstance(), "upgrades");
        border();
        render(viewer);
        setItem(closeSlot(), closeButton(viewer));
        MineClans.getInstance().getSounds().playMenuOpen(viewer);
    }

    private static String title(Player viewer, Faction faction) {
        return MineClans.getInstance().getMessages(viewer).getText(BASE_PATH + "title",
                "%faction%", faction.getDisplayName());
    }

    private void border() {
        Material pane = config.material("border-material", "GRAY_STAINED_GLASS_PANE", "STAINED_GLASS_PANE");
        short data = config.data("border-data", (short) 7);
        MenuItem filler = new MenuItem(pane, 1, data, " ");
        int rows = getSize() / 9;
        for (int slot = 0; slot < getSize(); slot++) {
            int row = slot / 9;
            int column = slot % 9;
            if (row == 0 || row == rows - 1 || column == 0 || column == 8) {
                setItem(slot, filler);
            }
        }
    }

    private int closeSlot() {
        return config.number("close-slot", UpgradesMenuLayout.closeSlot(getSize()));
    }

    private MenuItem closeButton(Player viewer) {
        Material material = config.material("close-material", "BARRIER");
        return new MenuItem(material, 1, (short) 0,
                MineClans.getInstance().getMessages(viewer).getText(BASE_PATH + "close.name"),
                MineClans.getInstance().getMessages(viewer).getText(BASE_PATH + "close.lore")) {
            @Override
            public void onClick(Player player, int slot) {
                player.closeInventory();
            }
        };
    }

    private void render(Player viewer) {
        boolean leader = service.canPurchase(faction, viewer);
        UpgradeType[] types = {UpgradeType.MEMBER_CAP, UpgradeType.POWER_CAP, UpgradeType.CHEST_PAGES,
                UpgradeType.HOME_SLOTS};
        int[] slots = UpgradesMenuLayout.iconSlots(getSize(), types.length);
        for (int i = 0; i < types.length; i++) {
            setItem(slots[i], icon(types[i], viewer, leader));
        }
    }

    private MenuItem icon(UpgradeType type, Player viewer, boolean leader) {
        ConfigWrapper messages = MineClans.getInstance().getMessages(viewer);
        List<String> lore = new ArrayList<>();
        lore.add(messages.getText(BASE_PATH + "level").replace("%level%",
                String.valueOf(faction.getUpgradeLevel(type))));
        Tier tier = service.nextTier(faction, type);
        if (tier == null) {
            lore.add(messages.getText(BASE_PATH + "max_level"));
        } else {
            String effect = type == UpgradeType.CHEST_PAGES
                    ? messages.getText(BASE_PATH + "next_effect.chest_pages").replace("%value%",
                            String.valueOf(tier.value))
                    : messages.getText(BASE_PATH + "next_effect." + type.key()).replace("%value%",
                            String.valueOf(tier.value));
            lore.add(messages.getText(BASE_PATH + "next_effect_line").replace("%effect%", effect));
            for (Requirement requirement : service.canUpgrade(faction, viewer, tier)) {
                String key = requirement.passed ? BASE_PATH + "requirement.passed" : BASE_PATH + "requirement.failed";
                lore.add(messages.getText(key).replace("%requirement%",
                        requirement.localize(catalog -> messages.getText(catalog))));
            }
            lore.add(leader ? messages.getText(BASE_PATH + "click") : messages.getText(BASE_PATH + "leader_only"));
        }
        Material material = config.material("icons." + type.key(), type.icon);
        return new MenuItem(material, 1, (short) 0, messages.getText(BASE_PATH + "icon." + type.key()), lore) {
            @Override
            public void onClick(Player player, int slot) {
                MineClans plugin = MineClans.getInstance();
                if (!service.canPurchase(faction, player)) {
                    // Disbanded clan or lost role: the menu is stale, so close it instead of offering a purchase.
                    player.sendMessage(plugin.getMessages(player).getText("features.upgrades.leader-only"));
                    player.closeInventory();
                    return;
                }
                if (tier == null) {
                    // Maximum level: say so, instead of a silent click.
                    player.sendMessage(plugin.getMessages(player).getText("features.upgrades.max-level"));
                    plugin.getSounds().playUpgradeFail(player);
                    return;
                }
                service.upgrade(faction, player, type, tier, () -> {
                    if (player.isOnline() && InventoryUtil.getTopInventory(player).getHolder() == UpgradesMenu.this) {
                        render(player);
                    }
                });
            }
        };
    }

    public Faction getFaction() {
        return faction;
    }

    public Player getViewer() {
        return viewer;
    }
}
