package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;

public class FactionsMapCommand {
    public static void onCommand(Player player, ModernArguments args) {
        MineClans plugin = MineClans.getInstance();
        if (plugin.getConfigService().isEnabled("map")) {
            new com.arkflame.mineclans.features.MapFeature(plugin).execute(player, args.getArgs(1));
            return;
        }
        FactionsMapModeCommand.onCommand(player, args);
    }
}
