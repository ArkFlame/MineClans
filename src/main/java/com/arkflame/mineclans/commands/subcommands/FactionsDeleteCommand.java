package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.AdminDeleteResult;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;

public class FactionsDeleteCommand {
    public static void onCommand(Player player, ModernArguments args) {
        String basePath = "factions.delete.";
        String factionName = args.getText(1);

        if (factionName == null || factionName.isEmpty()) {
            ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "usage"));
            return;
        }

        if (!player.hasPermission("mineclans.admin.delete")) {
            ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "no_permission"));
            return;
        }

        MineClans.getInstance().getFactionLifecycleService()
                .deleteAsAdmin(factionName, player.getUniqueId())
                .thenAccept(result -> MineClans.runForEntity(player, () -> {
                    if (result.isSuccess()) {
                        ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player)
                                .getText(basePath + "success").replace("%faction%", result.getFactionName()));
                    } else {
                        ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player)
                                .getText(basePath + "error").replace("%message%", result.getErrorMessage()));
                    }
                }));
    }
}