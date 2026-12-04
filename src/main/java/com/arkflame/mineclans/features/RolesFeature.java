package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.menus.MenuConfig;
import com.arkflame.mineclans.menus.RoleEditorMenu;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.services.RolesService;

public final class RolesFeature extends FeatureCommand {
    public RolesFeature(MineClans plugin) {
        super(plugin, "roles", "roles");
    }

    private RolesService service() {
        return plugin.getRolesService();
    }

    @Override
    public void execute(Player player, String[] args) {
        if (!player.hasPermission("mineclans.roles")) {
            send(player, "no-permission");
            return;
        }
        FactionPlayer member = member(player);
        Faction own = member == null ? null : member.getFaction();
        if (own == null) {
            send(player, "no-clan");
            return;
        }
        if (args.length == 0 && service().enabled() && MenuConfig.feature(plugin, "role-editor").enabled(true)) {
            new RoleEditorMenu(player, own).openInventory(player);
            return;
        }
        if (args.length == 0) {
            query(player, () -> {
                List<String> lines = new ArrayList<>();
                for (Rank rank : Rank.values()) {
                    StringBuilder line = new StringBuilder(rank.name().toLowerCase(Locale.ROOT)).append(":");
                    for (Map.Entry<String, Boolean> entry : service().values(own, rank).entrySet()) {
                        line.append(' ').append(entry.getKey()).append('=')
                                .append(entry.getValue() ? "allow" : "deny");
                    }
                    lines.add(line.toString());
                }
                return lines;
            }, lines -> {
                send(player, "roles.header", "%faction%", own.getName());
                for (String line : lines) {
                    send(player, "roles.row", "%role%", line);
                }
            });
            return;
        }
        if (args.length == 2 && "reset".equalsIgnoreCase(args[0])) {
            if (member.getRank().isLowerThan(Rank.LEADER)) {
                send(player, "roles.no-permission");
                return;
            }
            query(player, () -> {
                service().clear(own);
                return true;
            }, ignored -> send(player, "roles.reset"));
            return;
        }
        if (args.length != 4 || !"set".equalsIgnoreCase(args[0])) {
            send(player, "roles.usage");
            return;
        }
        if (member.getRank().isLowerThan(Rank.LEADER)) {
            send(player, "roles.no-permission");
            return;
        }
        Rank role = RolesService.parseRole(args[1]);
        String permission = args[2].toLowerCase(Locale.ROOT);
        boolean allow = "allow".equalsIgnoreCase(args[3]) || "true".equalsIgnoreCase(args[3]);
        boolean deny = "deny".equalsIgnoreCase(args[3]) || "false".equalsIgnoreCase(args[3]);
        if (role == null || (!allow && !deny) || !service().permissions().contains(permission)) {
            send(player, "roles.usage");
            return;
        }
        query(player, () -> service().set(own, role, permission, allow), saved -> send(player,
                saved ? "roles.saved" : "roles.usage",
                "%role%", role.name().toLowerCase(Locale.ROOT),
                "%permission%", permission,
                "%value%", allow ? "allow" : "deny"));
    }

    @Override
    public List<String> complete(Player player, String[] args) {
        if (args.length == 1) {
            return Arrays.asList("set", "reset");
        }
        if (args.length == 2 && "set".equalsIgnoreCase(args[0])) {
            List<String> roles = new ArrayList<>();
            for (Rank rank : Rank.values()) {
                roles.add(rank.name().toLowerCase(Locale.ROOT));
            }
            return roles;
        }
        if (args.length == 3 && "set".equalsIgnoreCase(args[0])) {
            return service().permissions();
        }
        if (args.length == 4 && "set".equalsIgnoreCase(args[0])) {
            return Arrays.asList("allow", "deny");
        }
        return Collections.emptyList();
    }
}
