package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.DepositResult;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.utils.AmountParser;
import com.arkflame.mineclans.utils.NumberUtil;

public class FactionsDepositCommand {
    public static void onCommand(Player player, ModernArguments args) {
        onCommand(player, args.getText(1));
    }

    /** Typed amount from /f deposit or the chat prompt. Parsed by {@link AmountParser}; refused text is echoed. */
    public static void onCommand(Player player, String rawAmount) {
        double amount = AmountParser.parse(rawAmount);
        if (Double.isNaN(amount)) {
            MineClans mineClans = MineClans.getInstance();
            ChatColors.sendMessage(player, mineClans.getMessages(player).getText("factions.deposit.invalid_amount")
                    .replace("%amount%", AmountParser.echo(rawAmount)));
            return;
        }
        onCommand(player, amount);
    }

    public static void onCommand(Player player, double amount) {
        String basePath = "factions.deposit.";
        MineClans mineClans = MineClans.getInstance();
        DepositResult depositResult = mineClans.getAPI().deposit(player, amount);

        switch (depositResult.getResultType()) {
            case SUCCESS:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "success").replace("%amount%", NumberUtil.formatBalance(amount)));
                break;
            case NOT_IN_FACTION:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "not_in_faction"));
                break;
            case CLAN_GONE:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "clan_gone"));
                break;
            case NO_PERMISSION:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "no_permission"));
                break;
            case NO_MONEY:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "no_money"));
                break;
            case ERROR:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "error"));
                break;
            case INVALID_AMOUNT:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "invalid_amount").replace("%amount%", NumberUtil.formatBalance(amount)));
                break;
            case NO_ECONOMY:
                ChatColors.sendMessage(player, mineClans.getMessages(player).getText(basePath + "no_economy"));
                break;
            default:
                break;
        }
    }
}
