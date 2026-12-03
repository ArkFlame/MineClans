package com.arkflame.mineclans.commands.subcommands;

import java.util.UUID;

import org.bukkit.Chunk;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.MineClansAPI;
import com.arkflame.mineclans.api.results.ClaimResult;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.utils.LocationUtil;
import com.arkflame.mineclans.utils.NumberUtil;

public class FactionsClaimCommand {
    private static final String BASE_PATH = "factions.claim.";

    public static void onCommand(Player player, ModernArguments args) {
        MineClans mineClans = MineClans.getInstance();
        MineClansAPI api = mineClans.getAPI();
        ConfigWrapper messages = mineClans.getMessages(player);

        if (!mineClans.getCfg().getBoolean("claims.enabled", true)) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "disabled")));
            return;
        }

        // Check if player is in a faction
        Faction faction = api.getFaction(player);
        if (faction == null) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "not_in_faction")));
            return;
        }

        // Check player permissions
        FactionPlayer factionPlayer = api.getFactionPlayer(player);
        if (factionPlayer == null || !factionPlayer.getRank().isEqualOrHigherThan(Rank.COLEADER)
                || !com.arkflame.mineclans.services.RoleGate.allowed(player, "claim")) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "no_permission")));
            return;
        }

        if (!LocationUtil.isChunkLoaded(player.getLocation())) {
            return;
        }

        int chunkX = player.getLocation().getBlockX() >> 4;
        int chunkZ = player.getLocation().getBlockZ() >> 4;
        String worldName = player.getLocation().getWorld().getName();

        // Check if overlaps with WorldGuard region
        if (MineClans.getInstance().getWorldGuardIntegration().chunkOverlapsRegion(chunkX, chunkZ, worldName)) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "overlaps_region")));
            return;
        }

        // Attempt to claim the chunk
        UUID factionId = faction.getId();
        MineClans.runDatabaseThenForEntity(player, () -> api.claimChunk(player, factionId, chunkX, chunkZ, worldName, true),
                result -> handleClaimResult(player, result, chunkX, chunkZ, worldName));
    }

    public static void handleClaimResult(Player player, ClaimResult result, int chunkX, int chunkZ, String worldName) {
        MineClans mineClans = MineClans.getInstance();
        ConfigWrapper messages = mineClans.getMessages(player);
        MineClansAPI api = mineClans.getAPI();
        String message = messages.getText(result.getMessagePath());
        ChunkCoordinate existingClaim = api.getClaimedChunks().getChunkAt(chunkX, chunkZ, worldName);
        Faction existingFaction = existingClaim != null
                ? mineClans.getFactionManager().getFactionIfCached(existingClaim.getFactionId())
                : null;
        String ownerName = existingFaction != null ? existingFaction.getDisplayName() : messages.getText("factions.unknown_clan");

        message = message
                .replace("%faction%", ownerName)
                .replace("%x%", String.valueOf(chunkX))
                .replace("%z%", String.valueOf(chunkZ));

        switch (result) {
            case CANCELLED:
                message = messages.getText("factions.claim.cancelled");
                ChatColors.sendMessage(player, ChatColors.color(message));
                break;
            case CLAIM_LIMIT_REACHED:
                FactionPlayer playerData = mineClans.getFactionPlayerManager().getIfCached(player.getUniqueId());
                Faction faction = playerData != null ? playerData.getFaction() : null;
                if (faction == null) {
                    ChatColors.sendMessage(player, ChatColors.color(message));
                    break;
                }
                ChatColors.sendMessage(player, ChatColors.color(message
                        .replace("%needed%", NumberUtil.formatPower(faction.getClaimedLandCount() + 1))
                        .replace("%faction_power%", NumberUtil.formatPower(faction.getPower()))
                        .replace("%hard_limit%", NumberUtil.formatPower(faction.getClaimLimit()))
                        ));
                break;
            default:
                ChatColors.sendMessage(player, ChatColors.color(message));
                break;
        }
        if (result.isSuccess()) {
            mineClans.getSounds().playClaim(player);
            if (mineClans.getBorders() != null) {
                mineClans.getBorders().highlight(player);
            }
        } else {
            mineClans.getSounds().playUpgradeFail(player);
        }
    }
}