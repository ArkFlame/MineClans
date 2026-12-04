package com.arkflame.mineclans.features;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.radar.RadarService;

/** Player toggle for the radar: /f radar shows nearby clan members, allies and (optionally) enemies. */
public final class RadarFeature extends FeatureCommand {

    public RadarFeature(MineClans plugin) {
        super(plugin, "radar", RadarService.FEATURE);
    }

    @Override
    public void execute(Player player, String[] args) {
        if (!player.hasPermission(RadarService.PERMISSION)) {
            send(player, "radar.no-permission");
            return;
        }
        boolean on = RadarService.getInstance().toggle(player.getUniqueId());
        send(player, on ? "radar.enabled" : "radar.disabled");
    }
}
