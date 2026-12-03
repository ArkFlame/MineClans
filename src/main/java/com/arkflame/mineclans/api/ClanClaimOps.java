package com.arkflame.mineclans.api;

import java.util.UUID;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.events.ClaimEvent;
import com.arkflame.mineclans.api.events.EventDispatcher;
import com.arkflame.mineclans.hooks.WorldGuardReflectionUtil;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.api.results.ClaimResult;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.features.AuditLogFeature;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/** Package-private delegate behind {@link MineClansAPI}; call through the facade. */
final class ClanClaimOps {
    private final ApiContext ctx;

    ClanClaimOps(ApiContext ctx) {
        this.ctx = ctx;
    }

    boolean isSameTeamCached(Player player, UUID toFactionId) {
        if (player == null || toFactionId == null) {
            return false;
        }
        FactionPlayer factionPlayer = ctx.factionPlayerManager.getIfCached(player.getUniqueId());
        Faction faction = factionPlayer == null ? null : factionPlayer.getFactionIfCached();
        return faction != null && toFactionId.equals(faction.getId());
    }

    boolean isSameTeam(Player player, UUID toFactionId) {
        if (player == null || toFactionId == null) {
            return false;
        }
        FactionPlayer factionPlayer = ctx.factionPlayerManager.getOrLoad(player.getUniqueId());
        if (factionPlayer == null) {
            return false;
        }
        Faction faction = factionPlayer.getFaction();
        if (faction == null) {
            return false;
        }
        return toFactionId.equals(faction.getId());
    }

    boolean unclaimChunk(Player player, UUID factionId, int x, int z, String worldName) {
        if (factionId == null) {
            return false;
        }
        ClaimedChunks claims = ctx.getClaimedChunks();
        if (!factionId.equals(claims.getClaimingFactionId(x, z, worldName))) {
            return false;
        }
        Faction faction = ctx.getFaction(factionId);
        if (faction != null && EventDispatcher.fireCancellable(
                new ClaimEvent(player, faction, x, z, worldName, ClaimEvent.Action.UNCLAIM))) {
            return false;
        }
        boolean unclaimed = claims.unclaimChunk(x, z, worldName, MineClans.getServerId(), true,
                error -> notifyClaimWriteFailed(player));
        if (unclaimed && faction != null) {
            AuditLogFeature.record(faction, actorName(player), "unclaim", chunkDetail(x, z, worldName));
        }
        return unclaimed;
    }

    private static String actorName(Player player) {
        return player == null ? "?" : player.getName();
    }

    /** Tells the player once that a queued claim change was not saved and was rolled back. Runs on the server thread. */
    private static void notifyClaimWriteFailed(Player player) {
        if (player == null) {
            return;
        }
        MineClans.runSync(() -> player.sendMessage(ChatColors.color(
                MineClans.getInstance().getMessages().getText("factions.claim.write_failed"))));
    }

    private static String chunkDetail(int x, int z, String worldName) {
        return worldName + " " + x + "," + z;
    }

    ClaimResult claimChunk(UUID claimingFaction, int x, int z, String worldName, boolean publishUpdate) {
        return claimChunk(null, claimingFaction, x, z, worldName, publishUpdate);
    }

    ClaimResult claimChunk(Player player, UUID claimingFaction, int x, int z, String worldName,
            boolean publishUpdate) {
        Faction faction = ctx.getFaction(claimingFaction);
        if (faction != null && EventDispatcher.fireCancellable(
                new ClaimEvent(player, faction, x, z, worldName, ClaimEvent.Action.CLAIM))) {
            return ClaimResult.CANCELLED;
        }
        // Soft WorldGuard dependency: refuse claims that overlap a protected region.
        WorldGuardReflectionUtil worldGuard = MineClans.getInstance().getWorldGuardIntegration();
        if (worldGuard != null && worldGuard.isEnabled()
                && worldGuard.chunkOverlapsRegion(x, z, worldName)) {
            return ClaimResult.CANCELLED;
        }
        ClaimedChunks claims = ctx.getClaimedChunks();
        synchronized (claims) {
            if (MineClans.getInstance().getDisbandTombstones().isDisbanded(claimingFaction)) {
                return ClaimResult.CLAN_GONE;
            }
            ClaimResult claimResult = canBeClaimed(claimingFaction, x, z, worldName);
            if (claimResult.isSuccess()) {
                // The in-memory claim is immediate; the row write is queued and told to the player if it fails
                // or is skipped because the clan started disbanding (the disband guard runs inside that write).
                claims.claimChunk(claimingFaction, x, z, worldName, MineClans.getServerId(), publishUpdate,
                        error -> notifyClaimWriteFailed(player));
                if (faction != null) {
                    AuditLogFeature.record(faction, actorName(player), "claim", chunkDetail(x, z, worldName));
                }
            }
            return claimResult;
        }
    }

    ClaimResult canBeClaimed(UUID claimingFactionId, int x, int z, String worldName) {
        // 1. Check if claiming faction exists
        Faction claimingFaction = ctx.getFaction(claimingFactionId);
        if (claimingFaction == null) {
            return ClaimResult.FACTION_NOT_FOUND;
        }

        // A chunk the faction already holds is "already claimed", even when the faction is at its limit.
        if (claimingFactionId.equals(ctx.getClaimedChunks().getClaimingFactionId(x, z, worldName))) {
            return ClaimResult.ALREADY_CLAIMED;
        }

        // 2. Check claim limits
        int currentClaims = claimingFaction.getClaimedLandCount();
        int maxClaims = claimingFaction.getClaimLimit();
        if (currentClaims >= maxClaims) {
            return ClaimResult.CLAIM_LIMIT_REACHED;
        }

        // 3. Check if original faction still exists
        ClaimedChunks claims = ctx.getClaimedChunks();
        UUID chunkFactionId = claims.getClaimingFactionId(x, z, worldName);
        if (chunkFactionId == null) {
            return ClaimResult.SUCCESS;
        }
        Faction chunkFaction = ctx.getFaction(chunkFactionId);
        if (chunkFaction == null) {
            return ClaimResult.CHUNK_FACTION_GONE;
        }

        // 4. Check if chunk is already claimed
        if (claimingFactionId.equals(chunkFactionId)) {
            return ClaimResult.ALREADY_CLAIMED;
        }

        // 5. Check adjacent claims for raiding
        boolean hasAdjacentClaim = false;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0)
                    continue;

                ChunkCoordinate adjacent = claims.getChunkAt(x + dx, z + dz, worldName);
                if (adjacent != null && claimingFactionId.equals(adjacent.getFactionId())) {
                    hasAdjacentClaim = true; // Has adjacent claim from claiming faction
                    break;
                }
            }
        }

        if (!hasAdjacentClaim) {
            return ClaimResult.NO_ADJACENT_CLAIM;
        }

        // 6. Check if enemy chunk is raidable
        if (!chunkFaction.canBeRaided()) {
            return ClaimResult.NOT_RAIDABLE;
        }

        return ClaimResult.SUCCESS;
    }

}
