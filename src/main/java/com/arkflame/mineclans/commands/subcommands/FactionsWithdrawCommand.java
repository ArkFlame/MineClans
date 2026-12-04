package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.WithdrawResult;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.utils.AmountParser;
import com.arkflame.mineclans.utils.NumberUtil;

public class FactionsWithdrawCommand {
    public static void onCommand(Player player, ModernArguments args) {
        onCommand(player, args.getText(1));
    }

    /** Typed amount from /f withdraw or the chat prompt. Parsed by {@link AmountParser}; refused text is echoed. */
    public static void onCommand(Player player, String rawAmount) {
        if (!com.arkflame.mineclans.services.RoleGate.allowed(player, "withdraw")) {
            ChatColors.sendMessage(player, ChatColor.RED + MineClans.getInstance().getMessages(player)
                    .getText("factions.withdraw.no_permission"));
            return;
        }
        double amount = AmountParser.parse(rawAmount);
        if (Double.isNaN(amount)) {
            ChatColors.sendMessage(player, ChatColor.RED + MineClans.getInstance().getMessages(player)
                    .getText("factions.withdraw.invalid_amount").replace("%amount%", AmountParser.echo(rawAmount)));
            return;
        }
        onCommand(player, amount);
    }

    public static void onCommand(Player player, double amount) {
        String basePath = "factions.withdraw.";
        if (!com.arkflame.mineclans.services.RoleGate.allowed(player, "withdraw")) {
            ChatColors.sendMessage(player, ChatColor.RED + MineClans.getInstance().getMessages(player)
                    .getText(basePath + "no_permission"));
            return;
        }
        WithdrawResult withdrawResult = MineClans.getInstance().getAPI().withdraw(player, amount);

        switch (withdrawResult.getResultType()) {
            case SUCCESS:
                ChatColors.sendMessage(player, ChatColor.GREEN + MineClans.getInstance().getMessages(player).getText(basePath + "success")
                        .replace("%amount%", NumberUtil.formatBalance(amount)));
                break;
            case NOT_IN_FACTION:
                ChatColors.sendMessage(player, ChatColor.RED + MineClans.getInstance().getMessages(player).getText(basePath + "not_in_faction"));
                break;
            case CLAN_GONE:
                ChatColors.sendMessage(player, ChatColor.RED + MineClans.getInstance().getMessages(player).getText(basePath + "clan_gone"));
                break;
            case NO_PERMISSION:
                ChatColors.sendMessage(player, ChatColor.RED + MineClans.getInstance().getMessages(player).getText(basePath + "no_permission"));
                break;
            case INSUFFICIENT_FUNDS:
                ChatColors.sendMessage(player, ChatColor.RED + MineClans.getInstance().getMessages(player).getText(basePath + "insufficient_funds")
                        .replace("%amount%", NumberUtil.formatBalance(amount)));
                break;
            case ERROR:
                ChatColors.sendMessage(player, ChatColor.RED + MineClans.getInstance().getMessages(player).getText(basePath + "error"));
                break;
            case INVALID_AMOUNT:
                ChatColors.sendMessage(player, ChatColor.RED + MineClans.getInstance().getMessages(player).getText(basePath + "invalid_amount")
                        .replace("%amount%", NumberUtil.formatBalance(amount)));
                break;
            case NO_ECONOMY:
                ChatColors.sendMessage(player, ChatColor.RED + MineClans.getInstance().getMessages(player).getText(basePath + "no_economy"));
                break;
            default:
                break;
        }
    }
}
