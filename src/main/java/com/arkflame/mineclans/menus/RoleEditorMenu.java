package com.arkflame.mineclans.menus;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.bukkit.Material;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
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

    private final Player viewer;
    private final Faction faction;
    private final MenuConfig config;

    public RoleEditorMenu(Player viewer, Faction faction) {
        super(title(viewer, faction), 6);
        this.viewer = viewer;
        this.faction = faction;
        this.config = MenuConfig.feature(MineClans.getInstance(), "role-editor");
        render();
        MineClans.getInstance().getSounds().playMenuOpen(viewer);
    }

    private static String title(Player viewer, Faction faction) {
        return MineClans.getInstance().getMessages(viewer).getText(BASE_PATH + "title",
                "%faction%", faction.getDisplayName());
    }

    private RolesService service() {
        return MineClans.getInstance().getRolesService();
    }

    /** The viewer's rank in this clan right now, or null when they are not a member of it. */
    private Rank liveRank(Player player) {
        MineClans plugin = MineClans.getInstance();
        FactionPlayer profile = plugin.getFactionPlayerManager().getIfCached(player.getUniqueId());
        Faction profileClan = profile == null ? null : profile.getFaction();
        return RolePermissionRules.viewerRank(faction.getId(),
                profileClan == null ? null : profileClan.getId(), profile == null ? null : profile.getRank());
    }

    private boolean disbanded() {
        return MineClans.getInstance().getDisbandTombstones().isDisbanded(faction.getId());
    }

    private void render() {
        ConfigWrapper messages = MineClans.getInstance().getMessages(viewer);
        List<String> permissions = permissions();
        Rank rank = liveRank(viewer);
        boolean editor = RolePermissionRules.mayEdit(rank);

        border();
        setItem(INFO_SLOT, new MenuItem(config.material("info-material", "BOOK"), 1, (short) 0,
                messages.getText(BASE_PATH + "info.name"), messages.getStringList(BASE_PATH + "info.lore")));
        if (RolePermissionRules.mayReset(rank, disbanded())) {
            setItem(RESET_SLOT, new MenuItem(config.material("reset-material", "TNT"), 1, (short) 0,
                    messages.getText(BASE_PATH + "reset.name"),
                    messages.getText(BASE_PATH + "reset.lore")) {
                @Override
                public void onClick(Player player, int slot) {
                    reset(player);
                }
            });
        }
        setItem(CLOSE_SLOT, new MenuItem(config.material("close-material", "BARRIER"), 1, (short) 0,
                messages.getText(BASE_PATH + "close")) {
            @Override
            public void onClick(Player player, int slot) {
                player.closeInventory();
            }
        });

        for (int row = 0; row < ROWS.size(); row++) {
            Rank role = ROWS.get(row);
            int base = (row + 1) * 9;
            boolean leaderRow = role == Rank.LEADER;
            setItem(base, roleLabel(role, leaderRow, messages));
            for (int column = 0; column < COLUMNS && column < permissions.size(); column++) {
                setItem(base + 1 + column, cell(role, permissions.get(column), leaderRow, editor, messages));
            }
        }
    }

    private void border() {
        Material pane = config.material("border-material", "CYAN_STAINED_GLASS_PANE", "STAINED_GLASS_PANE");
        short data = config.data("border-data", (short) 3);
        MenuItem filler = new MenuItem(pane, 1, data, " ");
        for (int slot = 0; slot < getSize(); slot++) {
            setItem(slot, filler);
        }
    }

    private MenuItem roleLabel(Rank role, boolean leaderRow, ConfigWrapper messages) {
        String name = messages.getText(BASE_PATH + "role.name").replace("%role%", role.name());
        String lore = messages.getText(BASE_PATH + (leaderRow ? "role.leader-lore" : "role.lore"));
        return new MenuItem(config.material("role-material", "NAME_TAG"), 1, (short) 0, name,
                Collections.singletonList(lore));
    }

    private MenuItem cell(Rank role, String permission, boolean leaderRow, boolean editor, ConfigWrapper messages) {
        boolean value = leaderRow || service().allows(faction, role, permission);
        String key = BASE_PATH + "cell." + (value ? "allow" : "deny");
        Material material = value ? config.material("allow-material", "LIME_DYE", "INK_SACK")
                : config.material("deny-material", "GRAY_DYE", "INK_SACK");
        short data = value ? config.data("allow-data", (short) 10) : config.data("deny-data", (short) 8);
        String name = messages.getText(key).replace("%permission%", permission);
        List<String> lore = Arrays.asList(
                messages.getText(BASE_PATH + "cell.lore").replace("%role%", role.name()),
                messages.getText(BASE_PATH + (leaderRow ? "cell.locked"
                        : editor ? "cell.click" : "cell.view-only")));
        return new MenuItem(material, 1, data, name, lore) {
            @Override
            public void onClick(Player player, int slot) {
                toggle(player, role, permission);
            }
        };
    }

    private List<String> permissions() {
        List<String> configured = service().permissions();
        return configured.size() <= COLUMNS ? configured : configured.subList(0, COLUMNS);
    }

    /** Applies one click through the pure rules, then redraws the grid in place. */
    private void toggle(Player player, Rank role, String permission) {
        MineClans plugin = MineClans.getInstance();
        ConfigWrapper messages = plugin.getMessages(player);
        Decision decision = RolePermissionRules.checkToggle(liveRank(player), role, permission,
                service().permissions(), disbanded());
        switch (decision) {
            case ALLOW:
                boolean next = RolePermissionRules.nextValue(service().allows(faction, role, permission));
                if (service().set(faction, role, permission, next)) {
                    ChatColors.sendMessage(player, messages.getText("features.roles.saved")
                            .replace("%role%", role.name().toLowerCase(Locale.ROOT))
                            .replace("%permission%", permission)
                            .replace("%value%", next ? "allow" : "deny"));
                }
                refresh();
                return;
            case DENY_LEADER_ROW:
                ChatColors.sendMessage(player, messages.getText("features.roles.locked"));
                return;
            case DENY_NOT_LEADER:
                ChatColors.sendMessage(player, messages.getText("features.roles.no-permission"));
                return;
            case DENY_DISBANDED:
                ChatColors.sendMessage(player, messages.getText("features.roles.disbanded"));
                player.closeInventory();
                return;
            default:
                return;
        }
    }

    private void reset(Player player) {
        if (!RolePermissionRules.mayReset(liveRank(player), disbanded())) {
            ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText("features.roles.no-permission"));
            return;
        }
        service().clear(faction);
        ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText("features.roles.reset"));
        refresh();
    }

    private void refresh() {
        render();
        viewer.openInventory(getInventory());
    }
}
