package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.services.BankMoveFlow;
import com.arkflame.mineclans.utils.AmountParser;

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
        // The move runs on the database lane; the reply is sent back on the player's thread exactly once.
        BankMoveFlow.withdraw(player, amount, BankMoveFlow.LIVE);
    }
}
