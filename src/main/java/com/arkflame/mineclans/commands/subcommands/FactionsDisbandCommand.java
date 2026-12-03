package com.arkflame.mineclans.commands.subcommands;

import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.DisbandResult;
import com.arkflame.mineclans.api.results.DisbandResult.DisbandResultState;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.services.CreationFeeLedger;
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
                    refundCreationFee(player, faction, messages, disbandResult.getRefund());
                }
                break;
            default:
                break;
        }
        });
    }

    /**
     * Pays the creation fee back to the clan owner's wallet, not to whichever leader disbands the clan. The owner is
     * told only when they are the one disbanding; a failed deposit is logged because the fee is already claimed.
     */
    private static void refundCreationFee(Player player, Faction faction, ConfigWrapper messages, double amount) {
        UUID owner = CreationFeeLedger.refundRecipient(faction.getOwner(), player.getUniqueId());
        if (!MineClans.getInstance().getCreationFeeService().giveBack(Bukkit.getOfflinePlayer(owner), amount)) {
            MineClans.getInstance().getLogger().severe("MineClans could not refund the clan creation fee of "
                    + amount + " to " + owner + " after disband");
            return;
        }
        if (owner.equals(player.getUniqueId())) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText("factions.disband.refund")
                    .replace("%amount%", String.valueOf(amount))));
        }
    }
}
