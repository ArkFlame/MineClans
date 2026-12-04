package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.services.BankMoveFlow;
import com.arkflame.mineclans.utils.AmountParser;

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

    /** Runs the deposit off the region thread; the reply comes back to the player once the move has finished. */
    public static void onCommand(Player player, double amount) {
        BankMoveFlow.deposit(player, amount, BankMoveFlow.LIVE);
    }
}
