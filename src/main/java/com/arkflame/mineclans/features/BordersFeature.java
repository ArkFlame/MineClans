package com.arkflame.mineclans.features;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.effects.BorderService;

/** Toggles the client-side claim border for the running player. */
public final class BordersFeature extends FeatureCommand {
    public BordersFeature(MineClans plugin) {
        super(plugin, "borders", BorderService.FEATURE);
    }

    @Override
    public void execute(Player player, String[] args) {
        if (args.length != 0) {
            send(player, "borders.usage");
            return;
        }
        if (!player.hasPermission(BorderService.PERMISSION)) {
            send(player, "borders.no-permission");
            return;
        }
        BorderService borders = plugin.getBorders();
        if (borders == null || !borders.isEnabled()) {
            send(player, "borders.disabled");
            return;
        }
        send(player, borders.toggle(player) ? "borders.enabled" : "borders.turned-off");
    }
}
