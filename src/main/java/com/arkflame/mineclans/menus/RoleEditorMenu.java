package com.arkflame.mineclans.menus;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.bukkit.Material;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.menus.Menu;
import com.arkflame.mineclans.modernlib.menus.items.MenuItem;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.services.RolePermissionRules;
import com.arkflame.mineclans.services.RolePermissionRules.Decision;
import com.arkflame.mineclans.services.RolesService;

/**
 * Leader-only grid of the per-role permissions. Rows are the roles, highest first, with the leader row fixed at the
 * top; columns are the configured permissions (the first eight). Row 0 holds the info button, reset and close.
 *
 * <p>Every click asks {@link RolePermissionRules} with the viewer's live rank, so a menu opened before a demotion
 * cannot keep editing. Writes go through {@link RolesService}, which keeps the database work off the player's thread.
 *
 * <p>The menu reads the plugin through {@link Host}. The live server supplies {@link Host#live()}; unit tests supply a
 * fake, so the click wiring is exercised without a running plugin.
 */
public final class RoleEditorMenu extends Menu {
    private static final String BASE_PATH = "menus.role-editor.";
    /** The rows from the top: the leader row (fixed), then the editable roles, highest rank first. */
    private static final List<Rank> ROWS = Collections.unmodifiableList(Arrays.asList(Rank.LEADER,
            Rank.COLEADER, Rank.MODERATOR, Rank.MEMBER, Rank.RECRUIT));
    private static final int COLUMNS = 8;
    private static final int INFO_SLOT = 0;
    private static final int RESET_SLOT = 7;
    private static final int CLOSE_SLOT = 8;

    /** Everything the menu reads from or writes to the plugin. */
    interface Host {
        String text(Player who, String path);

        List<String> lines(Player who, String path);

        String title(Player viewer, Faction faction);

        Material material(String path, String fallback, String... legacy);

        short data(String path, short fallback);

        void send(Player who, String text);

        void playOpen(Player viewer);

        /** The rank the viewer holds in the clan right now, or null when the live profile is another clan's. */
        Rank rankIn(Player viewer, UUID clan);

        boolean disbanded(UUID clan);

        List<String> permissions();

        boolean allows(Faction faction, Rank role, String permission);

        boolean set(Faction faction, Rank role, String permission, boolean allow);

        void clear(Faction faction);

        /** The plugin-backed host used by the server. */
        static Host live() {
            return new LiveHost();
        }
    }

    private final Player viewer;
    private final Faction faction;
    private final Host host;

    /** Shift, double, number-key and drop clicks must not flip a permission, so only plain clicks act here. */
    @Override
    public boolean plainClicksOnly() {
        return true;
    }

    public RoleEditorMenu(Player viewer, Faction faction) {
        this(viewer, faction, Host.live());
    }

    RoleEditorMenu(Player viewer, Faction faction, Host host) {
        super(host.title(viewer, faction), 6);
        this.viewer = viewer;
        this.faction = faction;
        this.host = host;
        render();
        host.playOpen(viewer);
    }

    /** The rank of the viewer in this clan right now. */
    private Rank liveRank(Player player) {
        return host.rankIn(player, faction.getId());
    }

    private boolean disbanded() {
        return host.disbanded(faction.getId());
    }

    private void render() {
        Rank rank = liveRank(viewer);
        List<String> permissions = permissions();
        boolean editor = RolePermissionRules.mayEdit(rank);

        border();
        setItem(INFO_SLOT, new MenuItem(host.material("info-material", "BOOK"), 1, (short) 0,
                host.text(viewer, BASE_PATH + "info.name"), host.lines(viewer, BASE_PATH + "info.lore")));
        if (RolePermissionRules.mayReset(rank, disbanded())) {
            setItem(RESET_SLOT, new MenuItem(host.material("reset-material", "TNT"), 1, (short) 0,
                    host.text(viewer, BASE_PATH + "reset.name"),
                    host.text(viewer, BASE_PATH + "reset.lore")) {
                @Override
                public void onClick(Player player, int slot) {
                    reset(player);
                }
            });
        }
        setItem(CLOSE_SLOT, new MenuItem(host.material("close-material", "BARRIER"), 1, (short) 0,
                host.text(viewer, BASE_PATH + "close")) {
            @Override
            public void onClick(Player player, int slot) {
                player.closeInventory();
            }
        });

        for (int row = 0; row < ROWS.size(); row++) {
            Rank role = ROWS.get(row);
            int base = (row + 1) * 9;
            boolean leaderRow = role == Rank.LEADER;
            setItem(base, roleLabel(role, leaderRow));
            for (int column = 0; column < COLUMNS && column < permissions.size(); column++) {
                setItem(base + 1 + column, cell(role, permissions.get(column), leaderRow, editor));
            }
        }
    }

    private void border() {
        Material pane = host.material("border-material", "CYAN_STAINED_GLASS_PANE", "STAINED_GLASS_PANE");
        short data = host.data("border-data", (short) 3);
        MenuItem filler = new MenuItem(pane, 1, data, " ");
        for (int slot = 0; slot < getSize(); slot++) {
            setItem(slot, filler);
        }
    }

    private MenuItem roleLabel(Rank role, boolean leaderRow) {
        String name = host.text(viewer, BASE_PATH + "role.name").replace("%role%", role.name());
        String lore = host.text(viewer, BASE_PATH + (leaderRow ? "role.leader-lore" : "role.lore"));
        return new MenuItem(host.material("role-material", "NAME_TAG"), 1, (short) 0, name,
                Collections.singletonList(lore));
    }

    private MenuItem cell(Rank role, String permission, boolean leaderRow, boolean editor) {
        boolean value = leaderRow || host.allows(faction, role, permission);
        String key = BASE_PATH + "cell." + (value ? "allow" : "deny");
        Material material = value ? host.material("allow-material", "LIME_DYE", "INK_SACK")
                : host.material("deny-material", "GRAY_DYE", "INK_SACK");
        short data = value ? host.data("allow-data", (short) 10) : host.data("deny-data", (short) 8);
        String name = host.text(viewer, key).replace("%permission%", permission);
        List<String> lore = Arrays.asList(
                host.text(viewer, BASE_PATH + "cell.lore").replace("%role%", role.name()),
                host.text(viewer, BASE_PATH + (leaderRow ? "cell.locked"
                        : editor ? "cell.click" : "cell.view-only")));
        return new MenuItem(material, 1, data, name, lore) {
            @Override
            public void onClick(Player player, int slot) {
                toggle(player, role, permission);
            }
        };
    }

    private List<String> permissions() {
        List<String> configured = host.permissions();
        return configured.size() <= COLUMNS ? configured : configured.subList(0, COLUMNS);
    }

    /** Applies one click through the pure rules, then redraws the grid in place. */
    private void toggle(Player player, Rank role, String permission) {
        Decision decision = RolePermissionRules.checkToggle(liveRank(player), role, permission,
                host.permissions(), disbanded());
        switch (decision) {
            case ALLOW:
                boolean next = RolePermissionRules.nextValue(host.allows(faction, role, permission));
                if (host.set(faction, role, permission, next)) {
                    host.send(player, host.text(player, "features.roles.saved")
                            .replace("%role%", role.name().toLowerCase(Locale.ROOT))
                            .replace("%permission%", permission)
                            .replace("%value%", next ? "allow" : "deny"));
                }
                refresh();
                return;
            case DENY_LEADER_ROW:
                host.send(player, host.text(player, "features.roles.locked"));
                return;
            case DENY_NOT_LEADER:
                host.send(player, host.text(player, "features.roles.no-permission"));
                return;
            case DENY_DISBANDED:
                host.send(player, host.text(player, "features.roles.disbanded"));
                player.closeInventory();
                return;
            default:
                return;
        }
    }

    private void reset(Player player) {
        if (!RolePermissionRules.mayReset(liveRank(player), disbanded())) {
            host.send(player, host.text(player, "features.roles.no-permission"));
            return;
        }
        host.clear(faction);
        host.send(player, host.text(player, "features.roles.reset"));
        refresh();
    }

    private void refresh() {
        render();
        viewer.openInventory(getInventory());
    }

    /** The server-backed host: every call goes to the live plugin, as the menu did before the seam. */
    private static final class LiveHost implements Host {
        private final MenuConfig config = MenuConfig.feature(MineClans.getInstance(), "role-editor");

        @Override
        public String text(Player who, String path) {
            return MineClans.getInstance().getMessages(who).getText(path);
        }

        @Override
        public List<String> lines(Player who, String path) {
            return MineClans.getInstance().getMessages(who).getStringList(path);
        }

        @Override
        public String title(Player viewer, Faction faction) {
            return MineClans.getInstance().getMessages(viewer).getText(BASE_PATH + "title",
                    "%faction%", faction.getDisplayName());
        }

        @Override
        public Material material(String path, String fallback, String... legacy) {
            return config.material(path, fallback, legacy);
        }

        @Override
        public short data(String path, short fallback) {
            return config.data(path, fallback);
        }

        @Override
        public void send(Player who, String text) {
            ChatColors.sendMessage(who, text);
        }

        @Override
        public void playOpen(Player viewer) {
            MineClans.getInstance().getSounds().playMenuOpen(viewer);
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
        public List<String> permissions() {
            List<String> all = service().permissions();
            if (MineClans.getInstance().getConfigService().isEnabled("claims")) {
                return all;
            }
            // Claiming is switched off, so the claim columns would do nothing: leave them out, the rest shift left.
            List<String> visible = new java.util.ArrayList<>(all);
            visible.removeIf(permission -> "claim".equalsIgnoreCase(permission)
                    || "unclaim".equalsIgnoreCase(permission));
            return visible;
        }

        @Override
        public boolean allows(Faction faction, Rank role, String permission) {
            return service().allows(faction, role, permission);
        }

        @Override
        public boolean set(Faction faction, Rank role, String permission, boolean allow) {
            return service().set(faction, role, permission, allow);
        }

        @Override
        public void clear(Faction faction) {
            service().clear(faction);
        }

        private static RolesService service() {
            return MineClans.getInstance().getRolesService();
        }
    }
}
