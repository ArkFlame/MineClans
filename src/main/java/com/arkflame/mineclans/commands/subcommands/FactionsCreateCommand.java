package com.arkflame.mineclans.commands.subcommands;

import java.util.UUID;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.CreateResult;
import com.arkflame.mineclans.api.results.CreateResult.CreateResultState;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.services.CreationFeeLedger.Settlement;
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

        // The fee is taken before the clan is written; settleCreationFee returns it if the creation does not succeed.
        // The charge is a Vault call that blocks on the server thread, so it runs on an async thread here and the
        // continuation returns to the creator's region. The command thread never waits on the global thread.
        CreationFeeService fees = mineClans.getCreationFeeService();
        final double fee = fees.cost();
        MineClans.runAsync(() -> {
            final CreationFeeService.Charge charge = fees.charge(player);
            MineClans.runForEntity(player, () -> afterCharge(player, messages, factionName, fees, charge, fee));
        });
    }

    /** Creator's region, after the fee decision. Refuses with the reason, or runs the database create. */
    private static void afterCharge(Player player, ConfigWrapper messages, String factionName,
            CreationFeeService fees, CreationFeeService.Charge charge, double fee) {
        String basePath = "factions.create.";
        if (charge == CreationFeeService.Charge.INSUFFICIENT) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(basePath + "fee-insufficient")
                    .replace("%cost%", String.valueOf(fee))));
            return;
        }
        if (charge == CreationFeeService.Charge.NO_ECONOMY) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(basePath + "fee-no-economy")));
            return;
        }
        MineClans mineClans = MineClans.getInstance();
        MineClans.runDatabaseThenForEntity(player, () -> mineClans.getAPI().create(player, factionName),
                createResult -> reportCreateResult(player, messages, factionName, fees, charge, fee, createResult));
    }

    /**
     * Maps a create result to its message key under {@code factions.create.}. A success without a clan has no
     * name to show, so it is reported as an error. A missing or unknown state also gets the error key, so the
     * player is never left without an answer.
     */
    static String messageKey(CreateResultState state, boolean hasFaction) {
        if (state == null) {
            return "error";
        }
        switch (state) {
            case ALREADY_HAVE_FACTION:
                return "already_have_faction";
            case FACTION_EXISTS:
                return "faction_exists";
            case NULL_NAME:
                return "usage";
            case SUCCESS:
                return hasFaction ? "success" : "error";
            case CANCELLED:
                return "cancelled";
            case INVALID_NAME:
                return "invalid_name";
            case ERROR:
            default:
                return "error";
        }
    }

    /**
     * Creator's region, after the database create. The fee settlement is a Vault call, so it runs on an async thread
     * first; the settlement message and the outcome then return to the creator's region, in the same order as before.
     */
    private static void reportCreateResult(Player player, ConfigWrapper messages, String factionName,
            CreationFeeService fees, CreationFeeService.Charge charge, double fee, CreateResult createResult) {
        boolean saved = createResult != null && createResult.getState() == CreateResultState.SUCCESS
                && createResult.getFaction() != null;
        UUID savedClan = saved ? createResult.getFaction().getId() : null;
        MineClans.runAsync(() -> {
            Settlement settlement = fees.settle(player, savedClan, charge, fee);
            MineClans.runForEntity(player, () -> {
                announceSettlement(player, messages, fee, settlement);
                reportOutcome(player, messages, factionName, createResult);
            });
        });
    }

    private static void reportOutcome(Player player, ConfigWrapper messages, String factionName,
            CreateResult createResult) {
        String basePath = "factions.create.";
        Faction faction = createResult == null ? null : createResult.getFaction();
        CreateResultState state = createResult == null ? null : createResult.getState();
        String key = messageKey(state, faction != null);

        if (state == CreateResultState.SUCCESS && faction != null) {
            Titles.sendTitle(player,
                    messages.getText("factions.create.title").replace("%faction%", faction.getDisplayName()),
                    messages.getText("factions.create.subtitle").replace("%faction%", faction.getDisplayName()),
                    10, 20, 10);
            MelodyUtil.playMelody(MineClans.getInstance(), player, Melody.FACTION_CREATE_MELODY);
            ChatColors.sendMessage(player, messages.getText(basePath + key).replace("%faction%", factionName));
            return;
        }
        ChatColors.sendMessage(player, messages.getText(basePath + key));
    }

    /** Creator's region. Tells the player whether the fee was kept or returned. */
    private static void announceSettlement(Player player, ConfigWrapper messages, double fee, Settlement settlement) {
        String basePath = "factions.create.";
        switch (settlement) {
            case KEPT:
                ChatColors.sendMessage(player, ChatColors.color(messages.getText(basePath + "fee-charged")
                        .replace("%cost%", String.valueOf(fee))));
                break;
            case RETURNED:
                ChatColors.sendMessage(player, ChatColors.color(messages.getText(basePath + "fee-returned")
                        .replace("%cost%", String.valueOf(fee))));
                break;
            case RETURN_FAILED:
                MineClans.getInstance().getLogger().severe("MineClans could not return the clan creation fee of "
                        + fee + " to " + player.getName() + " after a failed creation");
                break;
            default:
                break;
        }
    }
}
