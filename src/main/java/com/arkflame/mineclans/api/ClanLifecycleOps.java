package com.arkflame.mineclans.api;

import java.util.Objects;
import java.util.UUID;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.events.EventDispatcher;
import com.arkflame.mineclans.api.events.FactionCreateEvent;
import com.arkflame.mineclans.api.events.FactionDisbandEvent;
import com.arkflame.mineclans.api.events.FactionRenameEvent;
import com.arkflame.mineclans.api.results.CreateResult;
import com.arkflame.mineclans.api.results.CreateResult.CreateResultState;
import com.arkflame.mineclans.api.results.DisbandResult;
import com.arkflame.mineclans.api.results.DisbandResult.DisbandResultState;
import com.arkflame.mineclans.api.results.RenameDisplayResult;
import com.arkflame.mineclans.api.results.RenameDisplayResult.RenameDisplayResultState;
import com.arkflame.mineclans.api.results.RenameResult;
import com.arkflame.mineclans.api.results.RenameResult.RenameResultState;
import com.arkflame.mineclans.api.results.TransferResult;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.features.AuditLogFeature;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.utils.FactionNamingUtil;
import com.arkflame.mineclans.utils.NameUtil;

/** Package-private delegate behind {@link MineClansAPI}; call through the facade. */
final class ClanLifecycleOps {
    private final ApiContext ctx;

    ClanLifecycleOps(ApiContext ctx) {
        this.ctx = ctx;
    }

    CreateResult create(Player player, String factionName) {
        if (factionName == null) {
            return new CreateResult(CreateResultState.NULL_NAME, null);
        }

        if (!FactionNamingUtil.isValidName(factionName)) {
            return new CreateResult(CreateResultState.INVALID_NAME, null);
        }

        FactionPlayer factionPlayer = ctx.factionPlayerManager.getOrLoad(player.getUniqueId());
        if (factionPlayer == null) {
            return new CreateResult(CreateResultState.ERROR, null);
        }
        Faction faction = factionPlayer.getFaction();
        if (faction != null) {
            return new CreateResult(CreateResultState.ALREADY_HAVE_FACTION, null);
        }

        if (ctx.factionManager.getFaction(factionName) != null) {
            return new CreateResult(CreateResultState.FACTION_EXISTS, null);
        }

        FactionCreateEvent createEvent = EventDispatcher.fire(
                new FactionCreateEvent(player, factionName, null));
        if (createEvent.isCancelled()) {
            return new CreateResult(CreateResultState.CANCELLED, null);
        }

        try {
            // Create the faction
            faction = ctx.factionManager.createFaction(player.getUniqueId(), factionName);
            if (faction == null) {
                return new CreateResult(CreateResultState.FACTION_EXISTS, null);
            }
            ctx.redisProvider.createFaction(faction.getId(), player.getUniqueId(), factionName);

            // Add player to faction
            ctx.factionManager.addPlayer(faction.getId(), player.getUniqueId());
            ctx.redisProvider.addPlayer(faction.getId(), player.getUniqueId());

            // Save to database
            ctx.factionManager.saveFactionToDatabase(faction);

            // Save member to database
            ctx.provider.getMemberDAO().addMember(faction.getId(), player.getUniqueId());

            // Update player's faction
            ctx.factionPlayerManager.updateFaction(factionPlayer.getPlayerId(), faction);
            ctx.redisProvider.updateFaction(factionPlayer.getPlayerId(), faction.getName());

            // Update Rank
            ctx.factionPlayerManager.updateRank(factionPlayer.getPlayerId(), Rank.LEADER);
            ctx.factionPlayerManager.save(factionPlayer);
            ctx.provider.getRanksDAO().setRank(factionPlayer.getPlayerId(), Rank.LEADER);
            ctx.redisProvider.updateRank(factionPlayer.getPlayerId(), Rank.LEADER);
        } catch (IllegalArgumentException ex) {
            return new CreateResult(CreateResultState.ERROR, faction);
        }

        return new CreateResult(CreateResultState.SUCCESS, faction);
    }

    /**
     * Pays a disband refund to the clan owner without waiting on the server thread. The disband itself never waits on
     * economy, so a region caller pays the refund here and hops back to its own region from the continuation.
     */
    java.util.concurrent.CompletableFuture<Boolean> refundCreationFeeAsync(UUID owner, double amount) {
        return MineClans.getInstance().getCreationFeeService().giveBackAsync(owner, amount);
    }

    DisbandResult disband(Player player) {
        FactionPlayer factionPlayer = ctx.factionPlayerManager.getOrLoad(player.getUniqueId());
        if (factionPlayer == null) {
            return new DisbandResult(DisbandResultState.NO_FACTION);
        }
        Faction faction = factionPlayer.getFaction();
        if (faction == null) {
            return new DisbandResult(DisbandResultState.NO_FACTION);
        }
        if (factionPlayer.getRank().isLowerThan(Rank.LEADER)) {
            return new DisbandResult(DisbandResultState.NO_PERMISSION, faction);
        }
        FactionDisbandEvent disbandEvent = EventDispatcher.fire(
                new FactionDisbandEvent(player, faction, false));
        if (disbandEvent.isCancelled()) {
            return new DisbandResult(DisbandResultState.CANCELLED, faction);
        }
        MineClans.getInstance().getClaimedChunks().unclaimAllChunks(faction.getId());
        MineClans.getInstance().getClanChatHistory().forget(faction.getId());
        // Read the creation fee while the clan row still exists; the payout happens on the player's thread.
        double refund = MineClans.getInstance().getCreationFeeService().refundOwedOnDisband(faction.getId());
        ctx.factionPlayerManager.updateFaction(factionPlayer.getPlayerId(), null);
        ctx.factionPlayerManager.save(factionPlayer);
        for (UUID uuid : faction.getMembers()) {
            ctx.factionPlayerManager.updateFaction(uuid, null);
            ctx.factionPlayerManager.updateRank(uuid, Rank.RECRUIT);
            ctx.factionPlayerManager.save(uuid);
            ctx.provider.getRanksDAO().setRank(uuid, Rank.RECRUIT);
            ctx.redisProvider.updateRank(uuid, Rank.RECRUIT);
            ctx.redisProvider.updateFaction(uuid, null);
        }
        ctx.factionManager.disbandFaction(faction.getId());
        // removeFactionFromDatabase already deletes the score row, so only the
        // leaderboard cache needs invalidating here.
        ctx.factionManager.removeFactionFromDatabase(faction);
        MineClans.getInstance().getLeaderboardManager().invalidateAfterFactionRemoval();
        ctx.redisProvider.removeFaction(faction.getId());
        AuditLogFeature.recordDisband(faction.getName(), player.getName());
        return new DisbandResult(DisbandResultState.SUCCESS, faction, refund);
    }

    TransferResult transfer(Player player, String newOwnerName) {
        if (newOwnerName == null) {
            return new TransferResult(TransferResult.TransferResultState.NULL_NAME, null);
        }

        FactionPlayer factionPlayer = ctx.factionPlayerManager.getOrLoad(player.getUniqueId());
        Faction faction = factionPlayer == null ? null : factionPlayer.getFaction();

        if (faction == null) {
            return new TransferResult(TransferResult.TransferResultState.NO_FACTION, null);
        }

        UUID oldOwnerId = factionPlayer.getPlayerId();

        if (!oldOwnerId.equals(faction.getOwner())) {
            return new TransferResult(TransferResult.TransferResultState.NOT_OWNER, faction);
        }

        FactionPlayer newOwnerPlayer = ctx.factionPlayerManager.getOrLoad(newOwnerName);

        if (newOwnerPlayer == null || !faction.getMembers().contains(newOwnerPlayer.getPlayerId())) {
            return new TransferResult(TransferResult.TransferResultState.MEMBER_NOT_FOUND, faction);
        }

        UUID newOwnerId = newOwnerPlayer.getPlayerId();
        if (oldOwnerId.equals(newOwnerId)) {
            return new TransferResult(TransferResult.TransferResultState.SAME_OWNER, faction);
        }

        ctx.factionManager.updateFactionOwner(faction.getId(), newOwnerId);
        ctx.factionManager.saveFactionToDatabase(faction);
        ctx.redisProvider.updateFactionOwner(faction.getId(), newOwnerId);
        ctx.factionPlayerManager.updateRank(newOwnerId, Rank.LEADER);
        ctx.factionPlayerManager.save(newOwnerId);
        ctx.provider.getRanksDAO().setRank(newOwnerId, Rank.LEADER);
        ctx.redisProvider.updateRank(newOwnerId, Rank.LEADER);
        ctx.factionPlayerManager.updateRank(oldOwnerId, Rank.RECRUIT);
        ctx.factionPlayerManager.save(oldOwnerId);
        ctx.provider.getRanksDAO().setRank(oldOwnerId, Rank.RECRUIT);
        ctx.redisProvider.updateRank(oldOwnerId, Rank.RECRUIT);

        return new TransferResult(TransferResult.TransferResultState.SUCCESS, faction);
    }

    RenameResult rename(Player player, String newName) {
        if (newName == null) {
            return new RenameResult(null, RenameResultState.NULL_NAME);
        }

        FactionPlayer factionPlayer = ctx.factionPlayerManager
                .getOrLoad(player.getUniqueId());
        Faction playerFaction = factionPlayer == null ? null : factionPlayer.getFaction();

        Faction holder = MineClans.getInstance().getFactionManager().getFaction(newName);
        if (collidesWithAnotherClan(holder, playerFaction)) {
            return new RenameResult(null, RenameResultState.ALREADY_EXISTS);
        }

        if (!FactionNamingUtil.isValidName(newName)) {
            return new RenameResult(null, RenameResultState.INVALID_NAME);
        }

        if (playerFaction == null) {
            return new RenameResult(null, RenameResultState.NOT_IN_FACTION);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.LEADER)) {
            return new RenameResult(playerFaction, RenameResultState.NO_PERMISSION);
        }

        if (playerFaction.isRenameCooldown()) {
            return new RenameResult(playerFaction, RenameResultState.COOLDOWN);
        }

        if (EventDispatcher.fireCancellable(
                new FactionRenameEvent(player, playerFaction, playerFaction.getName(), newName))) {
            return new RenameResult(playerFaction, RenameResultState.CANCELLED);
        }

        String oldName = playerFaction.getName();
        try {
            if (!ctx.factionManager.updateFactionName(playerFaction.getId(), newName)) {
                return new RenameResult(playerFaction, RenameResultState.ALREADY_EXISTS);
            }
            ctx.factionManager.saveFactionToDatabase(playerFaction);
            ctx.redisProvider.updateName(playerFaction.getId(), newName);
        } catch (IllegalArgumentException ex) {
            return new RenameResult(playerFaction, RenameResultState.ERROR);
        }

        AuditLogFeature.record(playerFaction, player.getName(), "rename", oldName + " -> " + newName);
        return new RenameResult(playerFaction, RenameResultState.SUCCESS);
    }

    /**
     * True when a name lookup found a clan other than the one the player is renaming. A clan that already holds the
     * name, such as a change of case only, is not a collision.
     */
    static boolean collidesWithAnotherClan(Faction holder, Faction renaming) {
        if (holder == null) {
            return false;
        }
        return renaming == null || !Objects.equals(holder.getId(), renaming.getId());
    }

    RenameDisplayResult renameDisplay(Player player, String displayName) {
        if (displayName != null) {
            if (!NameUtil.isValidName(displayName)) {
                return new RenameDisplayResult(null, RenameDisplayResultState.INVALID_NAME);
            }
            FactionPlayer factionPlayer = ctx.factionPlayerManager
                    .getOrLoad(player.getUniqueId());
            Faction playerFaction = factionPlayer == null ? null : factionPlayer.getFaction();
            if (playerFaction != null) {
                try {
                    if (!displayName.toLowerCase().equals(playerFaction.getName())) {
                        return new RenameDisplayResult(playerFaction, RenameDisplayResultState.DIFFERENT_NAME);
                    }
                    ctx.factionManager.updateFactionDisplayName(playerFaction.getId(), displayName);
                    ctx.factionManager.saveFactionToDatabase(playerFaction);
                    ctx.redisProvider.updateDisplayName(playerFaction.getId(), displayName);
                } catch (IllegalArgumentException ex) {
                    return new RenameDisplayResult(playerFaction, RenameDisplayResultState.ERROR);
                }
                return new RenameDisplayResult(playerFaction, RenameDisplayResultState.SUCCESS);
            } else {
                return new RenameDisplayResult(null, RenameDisplayResultState.NOT_IN_FACTION);
            }
        } else {
            return new RenameDisplayResult(null, RenameDisplayResultState.NULL_NAME);
        }
    }

}
