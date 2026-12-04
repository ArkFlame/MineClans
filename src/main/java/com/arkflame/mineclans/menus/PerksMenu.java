package com.arkflame.mineclans.menus;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.bukkit.Material;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.menus.Menu;
import com.arkflame.mineclans.modernlib.menus.items.MenuItem;
import com.arkflame.mineclans.services.PerkService;
import com.arkflame.mineclans.services.RolePermissionRules;

/**
 * Clan perk shop: every perk shows its price, ownership and duration.
 *
 * <p>The menu reads the plugin through {@link Host}. The live server supplies {@link Host#live(PerkService)}; unit tests
 * supply a fake, so the click wiring is exercised without a running plugin. A buy click is refused unless the viewer
 * is, right now, the owner-leader of the clan the menu was opened for; {@link PerkService#purchase} repeats that check
 * and holds the clan's purchase gate while the charge settles.
 */
public final class PerksMenu extends Menu {
    /** Everything the menu reads from or writes to the plugin. */
    interface Host {
        /** A message under {@code features.perks.}, with {@code %placeholder%} pairs substituted. */
        String text(Player who, String key, String... replacements);

        List<PerkService.Perk> perks();

        boolean owns(Faction faction, PerkService.Perk perk);

        long remainingMinutes(Faction faction, PerkService.Perk perk);

        /** The rank the viewer holds in the clan right now, or null when the live profile is another clan's. */
        Rank rankIn(Player viewer, UUID clan);

        boolean disbanded(UUID clan);

        void send(Player who, String text);

        void purchase(Faction faction, Player player, PerkService.Perk perk, Runnable refresh);

        /** The plugin-backed host used by the server. */
        static Host live(PerkService service) {
            return new LiveHost(service);
        }
    }

    /** A perk purchase charges the clan bank; only a plain click may start one. */
    @Override
    public boolean plainClicksOnly() {
        return true;
    }

    private final Player viewer;
    private final Faction faction;
    private final Host host;

    public PerksMenu(PerkService service, Faction faction, Player viewer) {
        this(viewer, faction, Host.live(service));
    }

    PerksMenu(Player viewer, Faction faction, Host host) {
        super(host.text(viewer, "menu-title"), 3);
        this.viewer = viewer;
        this.faction = faction;
        this.host = host;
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
        for (PerkService.Perk perk : host.perks()) {
            if (slot >= getSize()) {
                break;
            }
            setItem(slot++, icon(perk));
        }
    }

    private MenuItem icon(PerkService.Perk perk) {
        List<String> lore = new ArrayList<>();
        lore.add(host.text(viewer, "menu-price", "%price%", String.valueOf(perk.price)));
        if (host.owns(faction, perk)) {
            lore.add(host.text(viewer, "menu-active", "%minutes%", String.valueOf(host.remainingMinutes(faction, perk))));
        } else {
            lore.add(host.text(viewer, "menu-buy"));
        }
        lore.add(host.text(viewer, "menu-effects"));
        return new MenuItem(perk.material, 1, (short) 0, "&6" + perk.name, lore) {
            @Override
            public void onClick(Player player, int slot) {
                buy(player, perk);
            }
        };
    }

    /** Buys one perk for the clan, but only for its owner-leader as of this click. */
    private void buy(Player player, PerkService.Perk perk) {
        UUID clanId = faction.getId();
        Rank rank = host.rankIn(player, clanId);
        boolean ownerLeader = rank != null && rank.isEqualOrHigherThan(Rank.LEADER)
                && player.getUniqueId().equals(faction.getOwner());
        if (!ownerLeader || host.disbanded(clanId)) {
            host.send(player, host.text(player, "leader-only"));
            return;
        }
        host.purchase(faction, player, perk, () -> {
            if (player.isOnline() && com.arkflame.mineclans.utils.InventoryUtil.getTopInventory(player)
                    .getHolder() == PerksMenu.this) {
                render();
            }
        });
    }

    /** The server-backed host: every call goes to the live plugin, as the menu did before the seam. */
    private static final class LiveHost implements Host {
        private final PerkService service;

        LiveHost(PerkService service) {
            this.service = service;
        }

        @Override
        public String text(Player who, String key, String... replacements) {
            return MineClans.getInstance().getMessages(who).getText("features.perks." + key, replacements);
        }

        @Override
        public List<PerkService.Perk> perks() {
            return service.perks();
        }

        @Override
        public boolean owns(Faction faction, PerkService.Perk perk) {
            return service.owns(faction, perk);
        }

        @Override
        public long remainingMinutes(Faction faction, PerkService.Perk perk) {
            return service.remainingMinutes(faction, perk);
        }

        @Override
        public Rank rankIn(Player viewer, UUID clan) {
            MineClans plugin = MineClans.getInstance();
            FactionPlayer profile = plugin.getFactionPlayerManager().getIfCached(viewer.getUniqueId());
            Faction profileClan = profile == null ? null : profile.getFaction();
            return RolePermissionRules.viewerRank(clan,
                    profileClan == null ? null : profileClan.getId(), profile == null ? null : profile.getRank());
        }

        @Override
        public boolean disbanded(UUID clan) {
            return MineClans.getInstance().getDisbandTombstones().isDisbanded(clan);
        }

        @Override
        public void send(Player who, String text) {
            who.sendMessage(text);
        }

        @Override
        public void purchase(Faction faction, Player player, PerkService.Perk perk, Runnable refresh) {
            service.purchase(faction, player, perk, refresh);
        }
    }
}
