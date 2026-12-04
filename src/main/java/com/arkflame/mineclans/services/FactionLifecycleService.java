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
import com.arkflame.mineclans.features.AchievementRewardService;
import com.arkflame.mineclans.features.AuditLogFeature;
import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.managers.FactionPlayerManager;
import com.arkflame.mineclans.managers.LeaderboardManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.providers.DatabaseTransaction;
import com.arkflame.mineclans.providers.ClanDataPurge;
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
    private final LifecycleHost host;

    /**
     * The plugin-singleton touchpoints of a clan delete. The default reads {@link MineClans#getInstance()}; tests pass
     * a fake so the order of tombstone, writes, cache purge and main-thread stages can be checked without a server.
     */
    interface LifecycleHost {
        DisbandTombstones tombstones();

        /** Queues work for the server thread (or runs it inline when the scheduler is gone). */
        void runOnServerThread(Runnable task);

        /** Drops level and other database-backed caches for a clan whose rows were just deleted. */
        void forgetClanCaches(UUID factionId);

        /** Drops the plugin-owned clan services: tags, welcome text, wars, claim flags and roles. */
        void forgetPluginServices(UUID factionId);

        /** Drops each member's pending bank amount prompt. Shared by admin delete and disband. */
        void forgetBankPrompts(java.util.Collection<UUID> memberIds);

        void recordDisband(String clanName, String actorName);

        /** The online player with this id, or null. The default host asks the server; tests answer directly. */
        Player onlinePlayer(UUID playerId);

        /** Fires {@code MemberLeaveEvent} for a member who left or was kicked. */
        void memberLeft(Player player, Faction faction, boolean kicked);

        /** Tells the achievement service that a clan's membership changed, so its rewards are evaluated again. */
        void clanChanged(UUID factionId);

        /** Drops a member from the cached clan. Its live form also refreshes score and power, which need the plugin. */
        void removeMember(Faction faction, UUID playerId);
    }

    /** Default host: every touchpoint goes through the plugin singleton, exactly as before the seam existed. */
    static final class SingletonHost implements LifecycleHost {
        @Override
        public DisbandTombstones tombstones() {
            return MineClans.getInstance().getDisbandTombstones();
        }

        @Override
        public Player onlinePlayer(UUID playerId) {
            return Bukkit.getPlayer(playerId);
        }

        @Override
        public void runOnServerThread(Runnable task) {
            MineClans.runSync(task);
        }

        @Override
        public void forgetClanCaches(UUID factionId) {
            MineClans plugin = MineClans.getInstance();
            if (plugin == null) {
                return;
            }
            ClanLevelService levels = plugin.getClanLevelService();
            if (levels != null) {
                levels.forget(factionId);
            }
        }

        @Override
        public void forgetPluginServices(UUID factionId) {
            MineClans plugin = MineClans.getInstance();
            if (plugin == null) {
                return;
            }
            if (plugin.getTagService() != null) {
                plugin.getTagService().forget(factionId);
            }
            plugin.getAchievementRewards().forget(factionId);
            if (plugin.getWelcomeService() != null) {
                plugin.getWelcomeService().forget(factionId);
            }
            if (plugin.getWarService() != null) {
                plugin.getWarService().forgetFaction(factionId);
            }
            if (plugin.getClaimFlags() != null) {
                plugin.getClaimFlags().forgetFaction(factionId);
            }
            if (plugin.getRolesService() != null) {
                plugin.getRolesService().forgetFaction(factionId);
            }
            // The in-game disband (FactionManager.disbandFaction and ClanLifecycleOps) clears these too. The admin
            // delete path used to skip them, so a deleted clan kept its quest, perk, slow-chat and chat-history state.
            if (plugin.getQuestService() != null) {
                plugin.getQuestService().forget(factionId);
            }
            if (plugin.getTaskService() != null) {
                plugin.getTaskService().forget(factionId);
            }
            if (plugin.getPerkService() != null) {
                plugin.getPerkService().forget(factionId);
            }
            com.arkflame.mineclans.features.SlowChatFeature.forget(factionId);
            com.arkflame.mineclans.features.ExtrasFeature.forgetClan(factionId);
            com.arkflame.mineclans.features.JoinRequestFeature.forgetClan(factionId);
            if (plugin.getClanChatHistory() != null) {
                plugin.getClanChatHistory().forget(factionId);
            }
        }

        @Override
        public void forgetBankPrompts(java.util.Collection<UUID> memberIds) {
            MineClans plugin = MineClans.getInstance();
            if (plugin == null || plugin.getFactionPlayerManager() == null) {
                return;
            }
            for (UUID memberId : memberIds) {
                FactionPlayer cached = plugin.getFactionPlayerManager().getIfCached(memberId);
                if (cached != null) {
                    cached.cancelEnteringAmount();
                }
            }
        }

        @Override
        public void recordDisband(String clanName, String actorName) {
            AuditLogFeature.recordDisband(clanName, actorName);
        }

        @Override
        public void memberLeft(Player player, Faction faction, boolean kicked) {
            EventDispatcher.fire(new MemberLeaveEvent(player, faction, kicked));
        }

        @Override
        public void clanChanged(UUID factionId) {
            AchievementRewardService.clanChanged(factionId);
        }

        @Override
        public void removeMember(Faction faction, UUID playerId) {
            faction.removeMember(playerId);
        }
    }

    public FactionLifecycleService(DatabaseExecutor databaseExecutor, DatabaseProvider provider,
            FactionManager factionManager, FactionPlayerManager factionPlayerManager,
            com.arkflame.mineclans.providers.redis.RedisProvider redisProvider,
            ClaimedChunks claimedChunks, LeaderboardManager leaderboardManager) {
        this(databaseExecutor, provider, factionManager, factionPlayerManager, redisProvider, claimedChunks,
                leaderboardManager, new SingletonHost());
    }

    FactionLifecycleService(DatabaseExecutor databaseExecutor, DatabaseProvider provider,
            FactionManager factionManager, FactionPlayerManager factionPlayerManager,
            com.arkflame.mineclans.providers.redis.RedisProvider redisProvider,
            ClaimedChunks claimedChunks, LeaderboardManager leaderboardManager, LifecycleHost host) {
        this.databaseExecutor = databaseExecutor;
        this.provider = provider;
        this.factionManager = factionManager;
        this.factionPlayerManager = factionPlayerManager;
        this.redisProvider = redisProvider;
        this.claimedChunks = claimedChunks;
        this.leaderboardManager = leaderboardManager;
        this.host = host;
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
            return CompletableFuture.completedFuture(drain.deleteNow(host.tombstones(),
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
        Player actor = actorId == null ? null : host.onlinePlayer(actorId);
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
        DisbandTombstones tombstones = host.tombstones();
        tombstones.mark(clanId);
        return drain.thenDelete(tombstones, clanId, databaseExecutor.getExecutor(), delete);
    }

    /**
     * Deletes the clan's rows and caches. Runs on a database thread after the drain. A failed transaction releases the
     * tombstone mark so the clan is not left half-disbanded; a failure after the commit keeps it.
     */
    void commitDelete(Faction faction, String actorName) throws Exception {
        UUID factionId = faction.getId();
        // Snapshot before the cache purge, which can empty the live member set.
        java.util.List<UUID> members = new java.util.ArrayList<>(faction.getMembers());
        DisbandTombstones tombstones = host.tombstones();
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
        host.forgetClanCaches(factionId);

        if (redisProvider != null) {
            redisProvider.removeFaction(factionId);
        }

        host.runOnServerThread(() -> {
            factionManager.removeFactionFromCache(faction);
            leaderboardManager.invalidateAfterFactionRemoval();
            forgetMainThreadClanState(factionId, members);
        });

        host.recordDisband(faction.getName(), actorName);
    }

    private void deleteFactionAndDependencies(UUID factionId) throws SQLException {
        ClanDataPurge.purge(provider, factionId);
    }

    /**
     * Main-thread state that the row delete cannot reach: the chunk map and holograms, tags, welcome text, wars,
     * claim flags and roles. Mirrors what {@code FactionManager.disbandFaction} clears on the admin path.
     */
    private void forgetMainThreadClanState(UUID factionId, java.util.Collection<UUID> members) {
        if (claimedChunks != null) {
            claimedChunks.unclaimAllChunks(factionId);
            claimedChunks.notifyClanReleased(factionId);
        }
        host.forgetPluginServices(factionId);
        host.forgetBankPrompts(members);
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

                host.forgetBankPrompts(java.util.Collections.singletonList(playerId));
                MineClans.runSync(() -> {
                    faction.removeMember(playerId);
                    if (redisProvider != null) {
                        redisProvider.removePlayer(factionId, playerId);
                    }
                });
                EventDispatcher.fire(new MemberLeaveEvent(Bukkit.getPlayer(playerId), faction, false));
                AchievementRewardService.clanChanged(factionId);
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

                host.runOnServerThread(() -> {
                    host.removeMember(faction, targetId);
                    if (redisProvider != null) {
                        redisProvider.removePlayer(factionId, targetId);
                    }
                });
                host.forgetBankPrompts(java.util.Collections.singletonList(targetId));
                host.memberLeft(host.onlinePlayer(targetId), faction, true);
                host.clanChanged(factionId);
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
                drain.deleteNow(host.tombstones(), factionId, () -> commitDisband(faction, actorId));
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

            if (EventDispatcher.fireCancellable(new FactionDisbandEvent(host.onlinePlayer(actorId), faction, false))) {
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
            Player actor = host.onlinePlayer(actorId);
            commitDelete(faction, actor == null ? "?" : actor.getName());
        } catch (Exception e) {
            MineClans.getInstance().getLogger().severe("Disband faction failed: " + e.getMessage());
        }
        return null;
    }

    /** Upper bound for a disband to wait on writers that were already running when the clan was marked. */
    static final long IN_FLIGHT_DRAIN_TIMEOUT_MILLIS = 10_000L;

}
