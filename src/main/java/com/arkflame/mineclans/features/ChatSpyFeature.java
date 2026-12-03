package com.arkflame.mineclans.features;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.managers.ChatSpyManager;

/** Staff toggle for read-only spying on faction and alliance chat from other factions. */
public final class ChatSpyFeature extends FeatureCommand {

    public ChatSpyFeature(MineClans plugin) {
        super(plugin, "chatspy", "chatspy");
    }

    @Override
    public void execute(Player player, String[] args) {
        if (!player.hasPermission(ChatSpyManager.PERMISSION)) {
            send(player, "chatspy.no-permission");
            return;
        }
        boolean spying = ChatSpyManager.getInstance().toggle(player.getUniqueId());
        send(player, spying ? "chatspy.enabled" : "chatspy.disabled");
    }
}
