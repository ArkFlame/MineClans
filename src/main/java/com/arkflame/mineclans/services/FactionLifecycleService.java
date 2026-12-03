package com.arkflame.mineclans.services;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;


import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.events.EventDispatcher;
import com.arkflame.mineclans.api.events.FactionDisbandEvent;
import com.arkflame.mineclans.api.events.MemberLeaveEvent;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.features.AuditLogFeature;
import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.managers.FactionPlayerManager;
import com.arkflame.mineclans.managers.LeaderboardManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.providers.DatabaseTransaction;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.daos.sql.FactionJoinHistoryDAO;
import com.arkflame.mineclans.providers.daos.sql.FactionPlayerDAO;
import com.arkflame.mineclans.providers.daos.sql.MemberDAO;
import com.arkflame.mineclans.providers.daos.sql.MarkerPreferenceDAO;
import com.arkflame.mineclans.providers.daos.sql.RanksDAO;
import com.arkflame.mineclans.providers.daos.sql.RelationsDAO;
import com.arkflame.mineclans.providers.daos.sql.ScoreDAO;
import com.arkflame.mineclans.providers.daos.sql.ClaimedChunksDAO;
import com.arkflame.mineclans.providers.daos.sql.ChestDAO;
import com.arkflame.mineclans.providers.daos.sql.InvitedDAO;
import com.arkflame.mineclans.api.results.AdminDeleteResult;

public class FactionLifecycleService {
    private final DatabaseExecutor databaseExecutor;
    private final DatabaseProvider provider;
    private final FactionManager factionManager;
    private final FactionPlayerManager factionPlayerManager;
    private final com.arkflame.mineclans.providers.redis.RedisProvider redisProvider;
    private final ClaimedChunks claimedChunks;
    private final LeaderboardManager leaderboardManager;
    private final FactionMembershipPolicy policy = new FactionMembershipPolicy();
    private final DisbandDrain drain;

    public FactionLifecycleService(DatabaseExecutor databaseExecutor, DatabaseProvider provider,
            FactionManager factionManager, FactionPlayerManager factionPlayerManager,
            com.arkflame.mineclans.providers.redis.RedisProvider redisProvider,
            ClaimedChunks claimedChunks, LeaderboardManager leaderboardManager) {
        this.databaseExecutor = databaseExecutor;
        this.provider = provider;
        this.factionManager = factionManager;
        this.factionPlayerManager = factionPlayerManager;
        this.redisProvider = redisProvider;
        this.claimedChunks = claimedChunks;
        this.leaderboardManager = leaderboardManager;
        this.drain = new DisbandDrain(this::shuttingDown, IN_FLIGHT_DRAIN_TIMEOUT_MILLIS,
                message -> MineClans.getInstance().getLogger().warning(message));
    }

    /** True while the plugin is disabling or the database executor no longer accepts work. */
    private boolean shuttingDown() {
        MineClans plugin = MineClans.getInstance();
        return databaseExecutor.getExecutor().isShutdown() || (plugin != null && plugin.isDisabling());
    }

    public CompletableFuture<AdminDeleteResult> deleteAsAdmin(String factionName, UUID actorId) {
        if (shuttingDown()) {
            // Plugin disabling: the checks and the delete run synchronously on this thread.
            AdminCheck check = adminCheck(factionName, actorId);
            if (check.rejection != null) {
                return CompletableFuture.completedFuture(check.rejection);
            }
            return CompletableFuture.completedFuture(drain.deleteNow(MineClans.getInstance().getDisbandTombstones(),
                    check.faction.getId(), () -> commitAdminDelete(check, factionName)));
        }
        return CompletableFuture.supplyAsync(() -> adminCheck(factionName, actorId), databaseExecutor.getExecutor())
                .thenCompose(check -> check.rejection != null
                        ? CompletableFuture.completedFuture(check.rejection)
                        : deleteAfterDrain(check.faction.getId(), () -> commitAdminDelete(check, factionName)));
    }

    /** A clan that passed the pre-delete checks, or the result that rejected it. */
    private static final class AdminCheck {
        final Faction faction;
        final Player actor;
        final AdminDeleteResult rejection;

        AdminCheck(Faction faction, Player actor, AdminDeleteResult rejection) {
            this.faction = faction;
            this.actor = actor;
            this.rejection = rejection;
        }
    }

    private AdminCheck adminCheck(String factionName, UUID actorId) {
        Faction faction = factionManager.getFaction(factionName);
        if (faction == null) {
            return new AdminCheck(null, null, AdminDeleteResult.error("Clan not found: " + factionName));
        }
        Player actor = actorId == null ? null : Bukkit.getPlayer(actorId);
        if (EventDispatcher.fireCancellable(new FactionDisbandEvent(actor, faction, true))) {
            return new AdminCheck(null, null, AdminDeleteResult.error("Disband cancelled by a plugin"));
        }
        return new AdminCheck(faction, actor, null);
    }

    private AdminDeleteResult commitAdminDelete(AdminCheck check, String factionName) {
        try {
            commitDelete(check.faction, check.actor == null ? "?" : check.actor.getName());
            return AdminDeleteResult.success(factionName);
        } catch (Exception e) {
            MineClans.getInstance().getLogger().severe("Admin delete failed for " + factionName + ": " + e.getMessage());
            return AdminDeleteResult.error("Delete failed: " + e.getMessage());
        }
    }

    /**
     * Marks the clan as disbanding (never waits), then runs {@code delete} once its in-flight writers have drained.
     * The wait happens on the drain's own thread, not on a database thread.
     */
    private <T> CompletableFuture<T> deleteAfterDrain(UUID clanId, Supplier<T> delete) {
        DisbandTombstones tombstones = MineClans.getInstance().getDisbandTombstones();
        tombstones.mark(clanId);
        return drain.thenDelete(tombstones, clanId, databaseExecutor.getExecutor(), delete);
    }

    /**
     * Deletes the clan's rows and caches. Runs on a database thread after the drain. A failed transaction releases the
     * tombstone mark so the clan is not left half-disbanded; a failure after the commit keeps it.
     */
    private void commitDelete(Faction faction, String actorName) throws Exception {
        UUID factionId = faction.getId();
        DisbandTombstones tombstones = MineClans.getInstance().getDisbandTombstones();
        boolean committed = false;
        try {
            provider.withTransaction(conn -> {
                deleteFactionAndDependencies(factionId);
                return null;
            });
            committed = true;
        } finally {
            if (!committed) {
                tombstones.unmark(factionId);
            }
        }
        forgetClanCaches(factionId);

        if (redisProvider != null) {
            redisProvider.removeFaction(factionId);
        }

        MineClans.runSync(() -> {
            factionManager.removeFactionFromCache(faction);
            leaderboardManager.invalidateAfterFactionRemoval();
        });

        AuditLogFeature.recordDisband(faction.getName(), actorName);
    }

    private void deleteFactionAndDependencies(UUID factionId) throws SQLException {
        ClaimedChunksDAO claimedChunksDAO = provider.getClaimedChunksDAO();
        ChestDAO chestDAO = provider.getChestDAO();
        ScoreDAO scoreDAO = provider.getScoreDAO();
        RanksDAO ranksDAO = provider.getRanksDAO();
        InvitedDAO invitedDAO = provider.getInvitedDAO();
        RelationsDAO relationsDAO = provider.getRelationsDAO();
        FactionJoinHistoryDAO joinHistoryDAO = provider.getFactionJoinHistoryDAO();
        MemberDAO memberDAO = provider.getMemberDAO();
        FactionPlayerDAO factionPlayerDAO = provider.getFactionPlayerDAO();

        claimedChunksDAO.unclaimAllChunks(factionId);
        chestDAO.deleteChest(factionId);
        scoreDAO.deleteScore(factionId);

        Collection<UUID> memberIds = memberDAO.getMembers(factionId);
        // deleteRanksByFaction already removes every rank row of the clan, so the
        // per-member delete would only duplicate the same work.
        ranksDAO.deleteRanksByFaction(factionId);

        invitedDAO.removeInvitedMembers(factionId);
        relationsDAO.removeRelationsById(factionId);
        relationsDAO.removeRelationsByTargetId(factionId);
        joinHistoryDAO.deleteByFaction(factionId);
        memberDAO.removeMembers(factionId);

        for (UUID memberId : memberIds) {
            factionPlayerDAO.updateFactionId(memberId, Optional.empty());
        }

        provider.getFactionDAO().removeFaction(factionId);
        provider.getUpgradeDAO().delete(factionId);
        provider.getQuestDAO().delete(factionId);
        provider.getPerkDAO().delete(factionId);
        provider.getClanProgressDAO().delete(factionId);
    }

    public CompletableFuture<Void> leaveFaction(UUID playerId, UUID factionId) {
        return CompletableFuture.runAsync(() -> {
            try {
                Faction faction = factionManager.getFaction(factionId);
                if (faction == null || !faction.isMember(playerId)) {
                    return;
                }

                FactionMembershipPolicy.PolicyResult result = policy.evaluate(
                        playerId, faction.getOwner(), faction.getMembers().size(),
                        FactionMembershipPolicy.Operation.LEAVE);

                if (result != FactionMembershipPolicy.PolicyResult.ALLOWED) {
                    return;
                }

                provider.withTransaction(conn -> {
                    FactionPlayerDAO playerDAO = provider.getFactionPlayerDAO();
                    MemberDAO memberDAO = provider.getMemberDAO();

                    playerDAO.updateFactionId(playerId, Optional.empty());
                    memberDAO.removeMember(factionId, playerId);
                    return null;
                });

                MineClans.runSync(() -> {
                    faction.removeMember(playerId);
                    if (redisProvider != null) {
                        redisProvider.removePlayer(factionId, playerId);
                    }
                });
                EventDispatcher.fire(new MemberLeaveEvent(Bukkit.getPlayer(playerId), faction, false));
            } catch (Exception e) {
                MineClans.getInstance().getLogger().severe("Leave faction failed: " + e.getMessage());
            }
        }, databaseExecutor.getExecutor());
    }

    public CompletableFuture<Void> kickPlayer(UUID actorId, UUID targetId, UUID factionId) {
        return CompletableFuture.runAsync(() -> {
            try {
                Faction faction = factionManager.getFaction(factionId);
                if (faction == null || !faction.isMember(actorId) || !faction.isMember(targetId)
                        || faction.getRank(actorId).isLowerThan(Rank.MODERATOR)
                        || faction.getRank(targetId).isEqualOrHigherThan(faction.getRank(actorId))) {
                    return;
                }

                FactionMembershipPolicy.PolicyResult result = policy.evaluate(
                        targetId, faction.getOwner(), faction.getMembers().size(),
                        FactionMembershipPolicy.Operation.KICK);

                if (result != FactionMembershipPolicy.PolicyResult.ALLOWED) {
                    return;
                }

                provider.withTransaction(conn -> {
                    FactionPlayerDAO playerDAO = provider.getFactionPlayerDAO();
                    MemberDAO memberDAO = provider.getMemberDAO();

                    playerDAO.updateFactionId(targetId, Optional.empty());
                    memberDAO.removeMember(factionId, targetId);
                    return null;
                });

                MineClans.runSync(() -> {
                    faction.removeMember(targetId);
                    if (redisProvider != null) {
                        redisProvider.removePlayer(factionId, targetId);
                    }
                });
                EventDispatcher.fire(new MemberLeaveEvent(Bukkit.getPlayer(targetId), faction, true));
            } catch (Exception e) {
                MineClans.getInstance().getLogger().severe("Kick player failed: " + e.getMessage());
            }
        }, databaseExecutor.getExecutor());
    }

    public CompletableFuture<Void> transferFaction(UUID factionId, UUID newOwnerId) {
        return CompletableFuture.runAsync(() -> {
            try {
                Faction faction = factionManager.getFaction(factionId);
                if (faction == null) {
                    return;
                }

                provider.withTransaction(conn -> {
                    provider.getFactionDAO().updateOwner(factionId, newOwnerId);
                    provider.getRanksDAO().setRank(newOwnerId, Rank.LEADER);
                    return null;
                });

                MineClans.runSync(() -> {
                    faction.setOwner(newOwnerId);
                    if (redisProvider != null) {
                        redisProvider.updateFactionOwner(factionId, newOwnerId);
                    }
                });
            } catch (Exception e) {
                MineClans.getInstance().getLogger().severe("Transfer faction failed: " + e.getMessage());
            }
        }, databaseExecutor.getExecutor());
    }

    public CompletableFuture<Void> disbandFaction(UUID factionId, UUID actorId) {
        if (shuttingDown()) {
            // Plugin disabling: the checks and the delete run synchronously on this thread.
            Faction faction = disbandCheck(factionId, actorId);
            if (faction != null) {
                drain.deleteNow(MineClans.getInstance().getDisbandTombstones(), factionId,
                        () -> commitDisband(faction, actorId));
            }
            return CompletableFuture.completedFuture(null);
        }
        return CompletableFuture.supplyAsync(() -> disbandCheck(factionId, actorId), databaseExecutor.getExecutor())
                .thenCompose(faction -> faction == null
                        ? CompletableFuture.<Void>completedFuture(null)
                        : deleteAfterDrain(factionId, () -> commitDisband(faction, actorId)));
    }

    /** The clan to disband, or null when the disband is not allowed or was cancelled (the reason is logged). */
    private Faction disbandCheck(UUID factionId, UUID actorId) {
        try {
            Faction faction = factionManager.getFaction(factionId);
            if (faction == null) {
                return null;
            }

            FactionMembershipPolicy.PolicyResult result = policy.evaluate(
                    actorId, faction.getOwner(), faction.getMembers().size(),
                    FactionMembershipPolicy.Operation.DISBAND);

            if (result != FactionMembershipPolicy.PolicyResult.ALLOWED) {
                return null;
            }

            if (EventDispatcher.fireCancellable(new FactionDisbandEvent(Bukkit.getPlayer(actorId), faction, false))) {
                return null;
            }
            return faction;
        } catch (Exception e) {
            MineClans.getInstance().getLogger().severe("Disband faction failed: " + e.getMessage());
            return null;
        }
    }

    /** Runs after the drain, on a database thread (or inline when shutting down). Failures are logged, not thrown. */
    private Void commitDisband(Faction faction, UUID actorId) {
        try {
            Player actor = Bukkit.getPlayer(actorId);
            commitDelete(faction, actor == null ? "?" : actor.getName());
        } catch (Exception e) {
            MineClans.getInstance().getLogger().severe("Disband faction failed: " + e.getMessage());
        }
        return null;
    }

    /** Upper bound for a disband to wait on writers that were already running when the clan was marked. */
    static final long IN_FLIGHT_DRAIN_TIMEOUT_MILLIS = 10_000L;

    /** Drops the in-memory progress and upgrade-point cache of a clan whose rows were just deleted. */
    private static void forgetClanCaches(UUID factionId) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null) {
            return;
        }
        ClanLevelService levels = plugin.getClanLevelService();
        if (levels != null) {
            levels.forget(factionId);
        }
    }
}
