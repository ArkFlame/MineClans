package com.arkflame.mineclans.menus;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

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
 *
 * <p>The menu reads the plugin through {@link Host}. The live server supplies {@link Host#live(QuestService)}; unit
 * tests supply a fake, so the click wiring runs without a running plugin. Only plain left and right clicks page.
 * A click after the viewer has left the clan, or after the clan was disbanded, closes the menu instead.
 */
public final class QuestsMenu extends Menu {
    private static final int PAGE_SIZE = 21;
    private static final int PREVIOUS_SLOT = 48;
    private static final int PAGE_SLOT = 49;
    private static final int NEXT_SLOT = 50;

    /** One quest as the menu shows it: the live service reduced to plain values. */
    static final class Entry {
        final String name;
        final String description;
        final int progress;
        final int target;
        final boolean completed;
        final boolean rewarded;
        final boolean daily;
        final double money;
        final int xp;
        final int points;

        Entry(String name, String description, int progress, int target, boolean completed, boolean rewarded,
                boolean daily, double money, int xp, int points) {
            this.name = name;
            this.description = description;
            this.progress = progress;
            this.target = target;
            this.completed = completed;
            this.rewarded = rewarded;
            this.daily = daily;
            this.money = money;
            this.xp = xp;
            this.points = points;
        }
    }

    /** Everything the menu reads from or asks of the plugin. */
    interface Host {
        /** A message from the viewer's catalog; no placeholders means the raw text. */
        String text(Player viewer, String key, String... placeholders);

        /** Every quest of the period lists, with this clan's progress. */
        List<Entry> entries(Faction faction);

        /** The clan the viewer belongs to right now, or null. */
        UUID currentClan(Player viewer);

        boolean disbanded(UUID clan);

        static Host live(QuestService service) {
            return new LiveHost(service);
        }
    }

    private final Host host;
    private final Faction faction;
    private final Player viewer;
    private int page;

    public QuestsMenu(QuestService service, Faction faction, int page) {
        this(service, faction, null, page);
    }

    public QuestsMenu(QuestService service, Faction faction, Player viewer, int page) {
        this(Host.live(service), faction, viewer, page);
    }

    QuestsMenu(Host host, Faction faction, Player viewer, int page) {
        super(host.text(viewer, "menus.quests.title"), 6);
        this.host = host;
        this.faction = faction;
        this.viewer = viewer;
        this.page = Math.max(1, page);
        render();
    }

    /** Only plain left and right clicks use the page arrows; shift, double, number-key, middle and drop do nothing. */
    @Override
    public boolean plainClicksOnly() {
        return true;
    }

    /** The page now shown, after clamping to the last page. */
    int page() {
        return page;
    }

    private String text(String key, String... placeholders) {
        return host.text(viewer, key, placeholders);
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
        Paginator<Entry> paginator = new Paginator<>(host.entries(faction), PAGE_SIZE);
        int pages = Math.max(1, paginator.getTotalPages());
        if (page > pages) {
            page = pages;
        }
        int slot = 0;
        for (Entry entry : paginator.getPage(page)) {
            setItem(9 + slot++, icon(entry));
        }
        setItem(PREVIOUS_SLOT, nav(Material.getMaterial("ARROW"), text("menus.quests.previous"), page > 1, page - 1));
        setItem(NEXT_SLOT, nav(Material.getMaterial("ARROW"), text("menus.quests.next"), page < pages, page + 1));
        setItem(PAGE_SLOT, new MenuItem(Material.getMaterial("BOOK"), 1, (short) 0,
                text("menus.quests.page", "%page%", String.valueOf(page), "%pages%", String.valueOf(pages))));
    }

    private MenuItem nav(Material material, String name, boolean active, int target) {
        return new MenuItem(material == null ? Material.PAPER : material, 1, (short) 0, name) {
            @Override
            public void onClick(Player player, int slot) {
                if (!stillInClan(player)) {
                    player.closeInventory();
                    return;
                }
                if (active) {
                    new QuestsMenu(host, faction, player, target).openInventory(player);
                }
            }
        };
    }

    /** True while the clan this menu was opened for still exists and the player is still in it. */
    private boolean stillInClan(Player player) {
        UUID clan = faction.getId();
        return !host.disbanded(clan) && clan.equals(host.currentClan(player));
    }

    private MenuItem icon(Entry entry) {
        List<String> lore = new ArrayList<>();
        lore.add("&7" + entry.description);
        lore.add(text("menus.quests.progress", "%progress%", String.valueOf(entry.progress),
                "%target%", String.valueOf(entry.target)));
        lore.add(entry.completed
                ? text(entry.rewarded ? "menus.quests.claimed" : "menus.quests.completed")
                : text(entry.daily ? "menus.quests.period_daily" : "menus.quests.period_weekly"));
        if (entry.money > 0) lore.add(text("menus.quests.reward_money", "%amount%", String.valueOf(entry.money)));
        if (entry.points > 0) lore.add(text("menus.quests.reward_points", "%amount%", String.valueOf(entry.points)));
        if (entry.xp > 0) lore.add(text("menus.quests.reward_xp", "%amount%", String.valueOf(entry.xp)));
        Material material = Material.getMaterial(entry.daily ? "PAPER" : "BOOK");
        return new MenuItem(material == null ? Material.PAPER : material, 1, (short) 0, "&6" + entry.name, lore);
    }

    /** The server-backed host: every call goes to the live plugin, as the menu did before the seam. */
    private static final class LiveHost implements Host {
        private final QuestService service;

        LiveHost(QuestService service) {
            this.service = service;
        }

        @Override
        public String text(Player viewer, String key, String... placeholders) {
            ConfigWrapper messages = MineClans.getInstance().getMessages(viewer);
            return placeholders.length == 0 ? messages.getText(key) : messages.getText(key, placeholders);
        }

        @Override
        public List<Entry> entries(Faction faction) {
            List<Entry> out = new ArrayList<>();
            for (Quest quest : service.quests()) {
                boolean completed = service.completed(faction, quest);
                boolean rewarded = completed && service.rewarded(faction, quest);
                out.add(new Entry(quest.name, quest.description, service.progress(faction, quest), quest.target,
                        completed, rewarded, quest.period == QuestService.Period.DAILY, quest.money, quest.xp,
                        quest.points));
            }
            return out;
        }

        @Override
        public UUID currentClan(Player viewer) {
            Faction clan = MineClans.getInstance().getAPI().getFaction(viewer);
            return clan == null ? null : clan.getId();
        }

        @Override
        public boolean disbanded(UUID clan) {
            return MineClans.getInstance().getDisbandTombstones().isDisbanded(clan);
        }
    }
}
