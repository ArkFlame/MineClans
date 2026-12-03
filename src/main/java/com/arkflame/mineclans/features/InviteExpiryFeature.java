package com.arkflame.mineclans.features;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.services.InviteExpiry;

public final class InviteExpiryFeature extends FeatureCommand {
    public InviteExpiryFeature(MineClans plugin) {
        super(plugin, "inviteexpiry", InviteExpiry.FEATURE);
    }

    @Override
    public void execute(Player player, String[] args) {
        if (args.length != 0) {
            send(player, "invite-expiry.usage");
            return;
        }
        int minutes = InviteExpiry.minutes(plugin.getConfigService().get(feature, "duration-minutes"));
        send(player, "invite-expiry.duration", "%minutes%", Integer.toString(minutes));
    }
}
