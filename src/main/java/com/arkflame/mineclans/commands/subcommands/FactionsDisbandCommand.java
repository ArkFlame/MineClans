package com.arkflame.mineclans.commands.subcommands;

import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.DisbandResult;
import com.arkflame.mineclans.api.results.DisbandResult.DisbandResultState;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.services.ConfigService;
import com.arkflame.mineclans.services.CreationFeeLedger;
import com.arkflame.mineclans.services.DisbandConfirmation;
import com.arkflame.mineclans.utils.Titles;
import com.arkflame.mineclans.utils.MelodyUtil;
import com.arkflame.mineclans.utils.MelodyUtil.Melody;

public class FactionsDisbandCommand {
    /** Pending {@code /f disband} prompts. In memory only; a restart drops them, which just means asking again. */
    private static final DisbandConfirmation CONFIRMATIONS = new DisbandConfirmation();

    public static void onCommand(Player player, ModernArguments args) {
        ConfigWrapper messages = MineClans.getInstance().getMessages(player);
        if (!awaitsConfirmation(player, args, messages)) {
            return;
        }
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
     * True when this run only asked for confirmation, so the disband must wait for {@code /f disband confirm}. False
     * when the switch in {@code disband-confirm.yml} is off, or the player confirmed inside the window.
     */
    static boolean awaitsConfirmation(Player player, ModernArguments args, ConfigWrapper messages) {
        ConfigService configs = MineClans.getInstance().getConfigService();
        if (configs == null || !configs.isEnabled(DisbandConfirmation.FEATURE)) {
            return false;
        }
        // Only a leader can disband, so anyone else gets the real "must be LEADER" reply without a prompt first.
        FactionPlayer cached = MineClans.getInstance().getFactionPlayerManager().getIfCached(player.getUniqueId());
        boolean known = cached != null;
        if (!mayAskToConfirm(known, known && cached.getFaction() != null, known ? cached.getRank() : null)) {
            return false;
        }
        int seconds = Math.max(1, configs.getInt(DisbandConfirmation.FEATURE, "window-seconds", 30));
        boolean confirmed = args.hasArg(0) && "confirm".equalsIgnoreCase(args.getText(0));
        DisbandConfirmation.Step step = CONFIRMATIONS.step(player.getUniqueId(), confirmed, seconds * 1000L,
                System.currentTimeMillis());
        if (step == DisbandConfirmation.Step.PROCEED) {
            return false;
        }
        ChatColors.sendMessage(player, messages.getText("factions.disband.confirm_required")
                .replace("%seconds%", String.valueOf(seconds)));
        return true;
    }

    /**
     * Whether a {@code /f disband} run may open the confirmation prompt. Only a cached leader may: a player with no
     * clan or a lower rank gets the real reply straight away. An uncached player keeps the prompt, because the
     * disband itself still checks the rank before anything is removed.
     */
    static boolean mayAskToConfirm(boolean known, boolean inClan, Rank rank) {
        if (!known) {
            return true;
        }
        if (!inClan) {
            return false;
        }
        return rank != null && !rank.isLowerThan(Rank.LEADER);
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
