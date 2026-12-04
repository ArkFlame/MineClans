package com.arkflame.mineclans.api;

import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.events.ClaimEvent;
import com.arkflame.mineclans.api.events.EventDispatcher;
import com.arkflame.mineclans.hooks.WorldGuardReflectionUtil;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.api.results.ClaimResult;
import com.arkflame.mineclans.claims.ClaimFillRules;
import com.arkflame.mineclans.claims.ClaimRules;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.features.AchievementRewardService;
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
        return claimChunk(player, claimingFaction, x, z, worldName, publishUpdate, null);
    }

    /**
     * As {@link #claimChunk(Player, UUID, int, int, String, boolean)}, with the WorldGuard answer for this chunk
     * supplied by the caller. The single-chunk command resolves it on the player's region, then runs this on the
     * database lane, which therefore never asks WorldGuard. A null {@code worldGuardOverlaps} asks WorldGuard here.
     */
    ClaimResult claimChunk(Player player, UUID claimingFaction, int x, int z, String worldName,
            boolean publishUpdate, Predicate<ClaimFillRules.Cell> worldGuardOverlaps) {
        Faction faction = ctx.getFaction(claimingFaction);
        if (faction != null && EventDispatcher.fireCancellable(
                new ClaimEvent(player, faction, x, z, worldName, ClaimEvent.Action.CLAIM))) {
            return ClaimResult.CANCELLED;
        }
        // Soft WorldGuard dependency: refuse claims that overlap a protected region. An unresolved answer from the
        // caller is refused by the caller's predicate (fail closed), so this never guesses.
        Predicate<ClaimFillRules.Cell> overlaps = worldGuardOverlaps != null ? worldGuardOverlaps
                : cell -> worldGuardOverlapsNow(cell.x, cell.z, worldName);
        if (overlaps.test(new ClaimFillRules.Cell(x, z))) {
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
                AchievementRewardService.clanChanged(claimingFaction);
            }
            return claimResult;
        }
    }

    /**
     * All-or-nothing claim of several chunks for one clan ({@code /f claim fill}). Runs on the database thread.
     * Every chunk is checked with the normal rules first; then the cancellable {@code ClaimEvent} and WorldGuard are
     * consulted for each chunk; then the whole set is written in one transaction and cached once. Any refusal
     * claims nothing.
     */
    ClaimResult claimChunks(Player player, UUID claimingFaction, List<ClaimFillRules.Cell> cells, String worldName) {
        return claimChunks(player, claimingFaction, cells, worldName, null);
    }

    /**
     * As {@link #claimChunks(Player, UUID, List, String)}, with the WorldGuard answer for each cell supplied by the
     * caller. The fill command resolves those answers on the thread that owns the region and passes them in, so the
     * database lane never asks WorldGuard. A null {@code worldGuardOverlaps} asks WorldGuard here, as before.
     */
    ClaimResult claimChunks(Player player, UUID claimingFaction, List<ClaimFillRules.Cell> cells, String worldName,
            Predicate<ClaimFillRules.Cell> worldGuardOverlaps) {
        ClaimedChunks claims = ctx.getClaimedChunks();
        if (MineClans.getInstance().getDisbandTombstones().isDisbanded(claimingFaction)) {
            return ClaimResult.CLAN_GONE;
        }
        for (ClaimFillRules.Cell cell : cells) {
            ClaimResult check = canBeClaimed(claimingFaction, cell.x, cell.z, worldName);
            if (!check.isSuccess()) {
                return check;
            }
        }
        Faction faction = ctx.getFaction(claimingFaction);
        WorldGuardReflectionUtil worldGuard = MineClans.getInstance().getWorldGuardIntegration();
        Predicate<ClaimFillRules.Cell> overlaps = worldGuardOverlaps != null ? worldGuardOverlaps
                : cell -> worldGuard != null && worldGuard.isEnabled()
                        && worldGuard.chunkOverlapsRegion(cell.x, cell.z, worldName);
        for (ClaimFillRules.Cell cell : cells) {
            if (faction != null && EventDispatcher.fireCancellable(
                    new ClaimEvent(player, faction, cell.x, cell.z, worldName, ClaimEvent.Action.CLAIM))) {
                return ClaimResult.CANCELLED;
            }
            if (overlaps.test(cell)) {
                return ClaimResult.CANCELLED;
            }
        }
        switch (claims.claimBatch(claimingFaction, cells, worldName, true)) {
            case OK:
                if (faction != null) {
                    for (ClaimFillRules.Cell cell : cells) {
                        AuditLogFeature.record(faction, actorName(player), "claim", chunkDetail(cell.x, cell.z, worldName));
                    }
                }
                return ClaimResult.SUCCESS;
            case BUSY:
            case TAKEN:
                return ClaimResult.ALREADY_CLAIMED;
            case SKIPPED:
                return ClaimResult.CLAN_GONE;
            default:
                return ClaimResult.WRITE_FAILED;
        }
    }

    /** Asks the soft WorldGuard dependency now. Only for callers that are allowed to touch WorldGuard here. */
    private static boolean worldGuardOverlapsNow(int x, int z, String worldName) {
        WorldGuardReflectionUtil worldGuard = MineClans.getInstance().getWorldGuardIntegration();
        return worldGuard != null && worldGuard.isEnabled() && worldGuard.chunkOverlapsRegion(x, z, worldName);
    }

    ClaimResult canBeClaimed(UUID claimingFactionId, int x, int z, String worldName) {
        // Gather the facts, then let the pure rule decide (see ClaimRules.decideClaim for the order).
        Faction claimingFaction = claimingFactionId == null ? null : ctx.getFaction(claimingFactionId);
        ClaimedChunks claims = ctx.getClaimedChunks();
        if (claims.isBatchReserved(x, z, worldName, MineClans.getServerId())) {
            // A batch claim (/f claim fill) is writing this chunk right now; its outcome is not known yet.
            return ClaimResult.ALREADY_CLAIMED;
        }
        UUID chunkFactionId = claims.getClaimingFactionId(x, z, worldName);
        Faction chunkFaction = chunkFactionId == null ? null : ctx.getFaction(chunkFactionId);
        boolean adjacent = false;
        if (claimingFaction != null && chunkFactionId != null && !claimingFactionId.equals(chunkFactionId)) {
            adjacent = hasAdjacentClaimOf(claims, claimingFactionId, x, z, worldName);
        }
        boolean raidable = chunkFaction != null && chunkFaction.canBeRaided();
        int claimed = claimingFaction == null ? 0 : claimingFaction.getClaimedLandCount();
        int limit = claimingFaction == null ? 0 : claimingFaction.getClaimLimit();
        return ClaimRules.decideClaim(claimingFaction != null, claimingFactionId, chunkFactionId,
                chunkFaction != null, claimed, limit, adjacent, raidable);
    }

    /** True when one of the eight neighbouring chunks belongs to {@code factionId}. */
    private static boolean hasAdjacentClaimOf(ClaimedChunks claims, UUID factionId, int x, int z, String worldName) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                ChunkCoordinate adjacent = claims.getChunkAt(x + dx, z + dz, worldName);
                if (adjacent != null && factionId.equals(adjacent.getFactionId())) {
                    return true;
                }
            }
        }
        return false;
    }

}
