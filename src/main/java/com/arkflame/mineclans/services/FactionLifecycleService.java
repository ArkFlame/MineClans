package com.arkflame.mineclans.services;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;


import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.events.EventDispatcher;
import com.arkflame.mineclans.api.events.FactionDisbandEvent;
import com.arkflame.mineclans.api.events.MemberJoinEvent;
import com.arkflame.mineclans.api.events.MemberLeaveEvent;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.features.AuditLogFeature;
import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.managers.FactionPlayerManager;
import com.arkflame.mineclans.managers.LeaderboardManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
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
    }

    public CompletableFuture<AdminDeleteResult> deleteAsAdmin(String factionName, UUID actorId) {
        return CompletableFuture.supplyAsync(() -> {
            Faction faction = factionManager.getFaction(factionName);
            if (faction == null) {
                return AdminDeleteResult.error("Clan not found: " + factionName);
            }

            Player actor = actorId == null ? null : Bukkit.getPlayer(actorId);
            if (EventDispatcher.fireCancellable(new FactionDisbandEvent(actor, faction, true))) {
                return AdminDeleteResult.error("Disband cancelled by a plugin");
            }

            try {
                provider.withTransaction(conn -> {
                    deleteFactionAndDependencies(faction.getId());
                    return null;
                });

                if (redisProvider != null) {
                    redisProvider.removeFaction(faction.getId());
                }

                MineClans.runSync(() -> {
                    factionManager.removeFactionFromCache(faction);
                    leaderboardManager.invalidateAfterFactionRemoval();
                });

                AuditLogFeature.recordDisband(faction.getName(), actor == null ? "?" : actor.getName());
                return AdminDeleteResult.success(factionName);
            } catch (Exception e) {
                MineClans.getInstance().getLogger().severe("Admin delete failed for " + factionName + ": " + e.getMessage());
                return AdminDeleteResult.error("Delete failed: " + e.getMessage());
            }
        }, databaseExecutor.getExecutor());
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

    public CompletableFuture<Void> joinFaction(UUID playerId, UUID factionId) {
        return CompletableFuture.runAsync(() -> {
            try {
                FactionPlayerDAO playerDAO = provider.getFactionPlayerDAO();
                MemberDAO memberDAO = provider.getMemberDAO();
                FactionJoinHistoryDAO joinHistoryDAO = provider.getFactionJoinHistoryDAO();
                Faction faction = factionManager.getFaction(factionId);
                if (faction == null) return;
                Player joining = Bukkit.getPlayer(playerId);
                if (EventDispatcher.fireCancellable(new MemberJoinEvent(joining, faction))) return;
                if (!memberDAO.addMemberBelowCap(factionId, playerId, faction.getMemberCap())) return;
                playerDAO.updateFactionId(playerId, Optional.of(factionId));

                FactionPlayer factionPlayer = factionPlayerManager.getOrLoad(playerId);
                String playerName = factionPlayer != null ? factionPlayer.getName() : "unknown";
                String serverName = MineClans.getServerId();
                joinHistoryDAO.recordJoin(UUID.randomUUID(), factionId, playerId, playerName, serverName);

                MineClans.runSync(() -> {
                    if (factionManager.getFaction(factionId) == faction) {
                        faction.addMember(playerId);
                        if (redisProvider != null) {
                            redisProvider.addPlayer(factionId, playerId);
                        }
                    }
                });
            } catch (Exception e) {
                MineClans.getInstance().getLogger().severe("Join faction failed: " + e.getMessage());
            }
        }, databaseExecutor.getExecutor());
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
        return CompletableFuture.runAsync(() -> {
            try {
                Faction faction = factionManager.getFaction(factionId);
                if (faction == null) {
                    return;
                }

                FactionMembershipPolicy.PolicyResult result = policy.evaluate(
                        actorId, faction.getOwner(), faction.getMembers().size(),
                        FactionMembershipPolicy.Operation.DISBAND);

                if (result != FactionMembershipPolicy.PolicyResult.ALLOWED) {
                    return;
                }

                if (EventDispatcher.fireCancellable(
                        new FactionDisbandEvent(Bukkit.getPlayer(actorId), faction, false))) {
                    return;
                }

                provider.withTransaction(conn -> {
                    deleteFactionAndDependencies(factionId);
                    return null;
                });

                if (redisProvider != null) {
                    redisProvider.removeFaction(factionId);
                }

                MineClans.runSync(() -> {
                    factionManager.removeFactionFromCache(faction);
                    leaderboardManager.invalidateAfterFactionRemoval();
                });
                Player actor = Bukkit.getPlayer(actorId);
                AuditLogFeature.recordDisband(faction.getName(), actor == null ? "?" : actor.getName());
            } catch (Exception e) {
                MineClans.getInstance().getLogger().severe("Disband faction failed: " + e.getMessage());
            }
        }, databaseExecutor.getExecutor());
    }
}
