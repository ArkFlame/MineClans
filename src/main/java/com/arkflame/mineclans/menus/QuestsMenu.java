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
import com.arkflame.mineclans.services.QuestService;
import com.arkflame.mineclans.services.QuestService.Quest;
import com.arkflame.mineclans.utils.Paginator;

/**
 * Paginated menu showing every daily and weekly clan quest with its progress.
 */
public final class QuestsMenu extends Menu {
    /** Page arrows only; a shift, double or middle click does not page through the list. */
    @Override
    public boolean plainClicksOnly() {
        return true;
    }

    private static final int PAGE_SIZE = 21;

    private final QuestService service;
    private final Faction faction;
    private int page;
    private final Player viewer;

    public QuestsMenu(QuestService service, Faction faction, int page) {
        this(service, faction, null, page);
    }

    private static String msg(Player viewer, String key, String... placeholders) {
        ConfigWrapper messages = MineClans.getInstance().getMessages(viewer);
        return placeholders.length == 0 ? messages.getText(key) : messages.getText(key, placeholders);
    }

    public QuestsMenu(QuestService service, Faction faction, Player viewer, int page) {
        super(msg(viewer, "menus.quests.title"), 6);
        this.service = service;
        this.faction = faction;
        this.viewer = viewer;
        this.page = Math.max(1, page);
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
            if (slot < 9 || slot >= 45 || slot % 9 == 0 || slot % 9 == 8) {
                setItem(slot, new MenuItem(pane, 1, data, " "));
            }
        }
        Paginator<Quest> paginator = new Paginator<>(service.quests(), PAGE_SIZE);
        int pages = Math.max(1, paginator.getTotalPages());
        if (page > pages) {
            page = pages;
        }
        int slot = 0;
        for (Quest quest : paginator.getPage(page)) {
            setItem(9 + slot++, icon(quest));
        }
        setItem(48, nav(Material.getMaterial("ARROW"), msg(viewer, "menus.quests.previous"), page > 1, page - 1));
        setItem(50, nav(Material.getMaterial("ARROW"), msg(viewer, "menus.quests.next"), page < pages, page + 1));
        setItem(49, new MenuItem(Material.getMaterial("BOOK"), 1, (short) 0,
                msg(viewer, "menus.quests.page", "%page%", String.valueOf(page), "%pages%", String.valueOf(pages))));
    }

    private MenuItem nav(Material material, String name, boolean active, int target) {
        MenuItem item = new MenuItem(material == null ? Material.PAPER : material, 1, (short) 0, name) {
            @Override
            public void onClick(Player player, int slot) {
                if (active) {
                    new QuestsMenu(service, faction, player, target).openInventory(player);
                }
            }
        };
        return item;
    }

    private MenuItem icon(Quest quest) {
        List<String> lore = new ArrayList<>();
        lore.add("&7" + quest.description);
        int progress = service.progress(faction, quest);
        lore.add(msg(viewer, "menus.quests.progress", "%progress%", String.valueOf(progress),
                "%target%", String.valueOf(quest.target)));
        lore.add(service.completed(faction, quest)
                ? msg(viewer, service.rewarded(faction, quest) ? "menus.quests.claimed" : "menus.quests.completed")
                : msg(viewer, quest.period == QuestService.Period.DAILY
                        ? "menus.quests.period_daily" : "menus.quests.period_weekly"));
        if (quest.money > 0) lore.add(msg(viewer, "menus.quests.reward_money", "%amount%", String.valueOf(quest.money)));
        if (quest.points > 0) lore.add(msg(viewer, "menus.quests.reward_points", "%amount%", String.valueOf(quest.points)));
        if (quest.xp > 0) lore.add(msg(viewer, "menus.quests.reward_xp", "%amount%", String.valueOf(quest.xp)));
        Material material = Material.getMaterial(quest.period == QuestService.Period.DAILY
                ? "PAPER" : "BOOK");
        return new MenuItem(material == null ? Material.PAPER : material, 1, (short) 0, "&6" + quest.name, lore);
    }
}
