package com.arkflame.mineclans.commands.subcommands;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.CreateResult;
import com.arkflame.mineclans.api.results.CreateResult.CreateResultState;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.services.CreationFeeService;
import com.arkflame.mineclans.utils.Titles;
import com.arkflame.mineclans.utils.FactionNamingUtil;
import com.arkflame.mineclans.utils.MelodyUtil;
import com.arkflame.mineclans.utils.MelodyUtil.Melody;

public class FactionsCreateCommand {
    public static void onCommand(Player player, ModernArguments args) {
        ConfigWrapper messages = MineClans.getInstance().getMessages(player);
        MineClans mineClans = MineClans.getInstance();
        String basePath = "factions.create."; 
        String rawName = args.getText(1);
        
        // 1. Check if null or empty first
        if (rawName == null || rawName.trim().isEmpty()) {
            ChatColors.sendMessage(player, messages.getText(basePath + "usage"));
            return;
        }

        // 2. Trim to remove accidental leading/trailing whitespace
        String factionName = rawName.trim();

        // 3. Length check (Specific error message is good UX)
        if (factionName.length() > FactionNamingUtil.MAX_LENGTH) {
            ChatColors.sendMessage(player, messages.getText(basePath + "name_too_long"));
            return;
        }

        if (!FactionNamingUtil.hasValidCharacters(factionName)) {
            ChatColors.sendMessage(player, messages.getText(basePath + "invalid_characters"));
            return;
        }

        // The fee is taken on the creator's thread before the clan is written; settleCreationFee
        // returns it if the creation does not succeed.
        CreationFeeService fees = mineClans.getCreationFeeService();
        final double fee = fees.cost();
        final CreationFeeService.Charge charge = fees.charge(player);
        if (charge == CreationFeeService.Charge.INSUFFICIENT) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(basePath + "fee-insufficient")
                    .replace("%cost%", String.valueOf(fee))));
            return;
        }
        if (charge == CreationFeeService.Charge.NO_ECONOMY) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(basePath + "fee-no-economy")));
            return;
        }

        MineClans.runDatabaseThenForEntity(player, () -> mineClans.getAPI().create(player, factionName),
                createResult -> reportCreateResult(player, messages, factionName, fees, charge, fee, createResult));
    }

    /** Creator's thread, after the database create. Settles the fee, then tells the player the outcome. */
    private static void reportCreateResult(Player player, ConfigWrapper messages, String factionName,
            CreationFeeService fees, CreationFeeService.Charge charge, double fee, CreateResult createResult) {
        String basePath = "factions.create.";
        settleCreationFee(player, messages, fees, charge, fee, createResult);
        Faction faction = createResult.getFaction();
        CreateResultState state = createResult.getState();

        switch (state) {
            case ALREADY_HAVE_FACTION:
                ChatColors.sendMessage(player, messages.getText(basePath + "already_have_faction"));
                break;
            case FACTION_EXISTS:
                ChatColors.sendMessage(player, messages.getText(basePath + "faction_exists"));
                break;
            case NULL_NAME:
                ChatColors.sendMessage(player, messages.getText(basePath + "usage"));
                break;
            case SUCCESS:
                Titles.sendTitle(player,
                        messages.getText("factions.create.title").replace("%faction%", faction.getDisplayName()),
                        messages.getText("factions.create.subtitle").replace("%faction%", faction.getDisplayName()),
                        10, 20, 10);
                MelodyUtil.playMelody(MineClans.getInstance(), player, Melody.FACTION_CREATE_MELODY);
                ChatColors.sendMessage(player, messages.getText(basePath + "success").replace("%faction%", factionName));
                break;
            case ERROR:
                ChatColors.sendMessage(player, messages.getText(basePath + "error"));
                break;
            case CANCELLED:
                ChatColors.sendMessage(player, messages.getText(basePath + "cancelled"));
                break;
            case INVALID_NAME:
                ChatColors.sendMessage(player, MineClans.getInstance().getMessages(player).getText(basePath + "invalid_name"));
                break;
            default:
                break;
        }
    }

    /** Creator's thread. Keeps the fee when the clan exists, otherwise pays it back. */
    private static void settleCreationFee(Player player, ConfigWrapper messages, CreationFeeService fees,
            CreationFeeService.Charge charge, double fee, CreateResult result) {
        if (charge != CreationFeeService.Charge.PAID) {
            return;
        }
        String basePath = "factions.create.";
        if (result.getState() == CreateResultState.SUCCESS && result.getFaction() != null) {
            fees.recordPaid(result.getFaction().getId(), fee);
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(basePath + "fee-charged")
                    .replace("%cost%", String.valueOf(fee))));
            return;
        }
        if (fees.giveBack(player, fee)) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(basePath + "fee-returned")
                    .replace("%cost%", String.valueOf(fee))));
        }
    }
}

