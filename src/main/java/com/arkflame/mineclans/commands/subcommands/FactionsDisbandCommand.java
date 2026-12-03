package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.DisbandResult;
import com.arkflame.mineclans.api.results.DisbandResult.DisbandResultState;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.utils.Titles;
import com.arkflame.mineclans.utils.MelodyUtil;
import com.arkflame.mineclans.utils.MelodyUtil.Melody;

public class FactionsDisbandCommand {
    public static void onCommand(Player player, ModernArguments args) {
        ConfigWrapper messages = MineClans.getInstance().getMessages(player);
        MineClans.runDatabaseThenForEntity(player, () -> MineClans.getInstance().getAPI().disband(player), disbandResult -> {
        DisbandResultState state = disbandResult.getState();
        String basePath = "factions.disband.";
        Faction faction = disbandResult.getFaction();

        switch (state) {
            case NO_PERMISSION:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "no_permission"));
                break;
            case CANCELLED:
                ChatColors.sendMessage(player, messages.getText(basePath + "cancelled"));
                break;
            case NO_FACTION:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "no_faction"));
                break;
            case SUCCESS:
                Titles.sendTitle(player,
                        messages.getText("factions.disband.title").replace("%faction%", faction.getDisplayName()),
                        messages.getText("factions.disband.subtitle").replace("%faction%", faction.getDisplayName()),
                        10, 20, 10);
                MelodyUtil.playMelody(MineClans.getInstance(), player, Melody.FACTION_DISBAND_MELODY);
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "success"));
                if (disbandResult.getRefund() > 0) {
                    refundCreationFee(player, messages, disbandResult.getRefund());
                }
                break;
            default:
                break;
        }
        });
    }

    /** Pays the creation fee back on the leader's thread; the message only follows a real deposit. */
    private static void refundCreationFee(Player player, ConfigWrapper messages, double amount) {
        if (MineClans.getInstance().getCreationFeeService().giveBack(player, amount)) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText("factions.disband.refund")
                    .replace("%amount%", String.valueOf(amount))));
        }
    }
}
