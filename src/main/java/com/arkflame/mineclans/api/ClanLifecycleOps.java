package com.arkflame.mineclans.api;

import java.util.Objects;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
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
import com.arkflame.mineclans.services.ClanRenameRefresh;
import com.arkflame.mineclans.services.RenameCharge;
import com.arkflame.mineclans.services.RenameRules;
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

        if (playerFaction.isRenameCooldown(renameMillis("cooldown-seconds", DEFAULT_RENAME_COOLDOWN_SECONDS))) {
            return new RenameResult(playerFaction, RenameResultState.COOLDOWN);
        }

        if (EventDispatcher.fireCancellable(
                new FactionRenameEvent(player, playerFaction, playerFaction.getName(), newName))) {
            return new RenameResult(playerFaction, RenameResultState.CANCELLED);
        }

        // The fee is taken first and given back on every path that does not finish the rename.
        double cost = RenameRules.cost(renameCost());
        RenameCharge wallet = new RenameCharge(MineClans.getInstance());
        RenameRules.Charge charge = wallet.charge(player.getUniqueId(), cost);
        if (charge == RenameRules.Charge.NO_ECONOMY) {
            return new RenameResult(playerFaction, RenameResultState.NO_ECONOMY);
        }
        if (charge == RenameRules.Charge.INSUFFICIENT) {
            return new RenameResult(playerFaction, RenameResultState.INSUFFICIENT_FUNDS);
        }
        boolean paid = charge == RenameRules.Charge.PAID;

        String oldName = playerFaction.getName();
        boolean renamedRow = false;
        boolean renamedMemory = false;
        try {
            // The database row goes first: its name column is UNIQUE and the check ignores case, so a clash is refused
            // here and no in-memory name changes until the row has the new one.
            if (!ctx.provider.getFactionDAO().renameFaction(playerFaction.getId(), newName)) {
                refundIfPaid(wallet, player, paid, cost);
                return new RenameResult(playerFaction, RenameResultState.ALREADY_EXISTS);
            }
            renamedRow = true;
            if (!ctx.factionManager.updateFactionName(playerFaction.getId(), newName)) {
                ctx.provider.getFactionDAO().renameFaction(playerFaction.getId(), oldName);
                refundIfPaid(wallet, player, paid, cost);
                return new RenameResult(playerFaction, RenameResultState.ALREADY_EXISTS);
            }
            renamedMemory = true;
            ctx.factionManager.saveFactionToDatabase(playerFaction);
            ctx.redisProvider.updateName(playerFaction.getId(), newName);
        } catch (RuntimeException ex) {
            if (!renamedMemory) {
                // Nothing in memory changed yet: undo the row and give the fee back, so the clan is left as it was.
                if (renamedRow) {
                    ctx.provider.getFactionDAO().renameFaction(playerFaction.getId(), oldName);
                }
                refundIfPaid(wallet, player, paid, cost);
                return new RenameResult(playerFaction, RenameResultState.ERROR);
            }
            // The clan already has the new name in memory and in its row. Only the follow-up sync failed: keep the
            // rename, report it, and log the sync failure for staff.
            MineClans.getInstance().getLogger().log(java.util.logging.Level.WARNING,
                    "MineClans renamed a clan but could not finish syncing it", ex);
        }

        AuditLogFeature.record(playerFaction, player.getName(), "rename", oldName + " -> " + newName);
        // Copies of the name outside the faction object (markers, holograms, leaderboard pages) refresh now.
        for (String failure : ClanRenameRefresh.run(playerFaction.getId(), oldName, newName,
                ClanRenameRefresh.production(MineClans.getInstance()))) {
            MineClans.getInstance().getLogger().log(java.util.logging.Level.WARNING,
                    "MineClans rename left a name copy stale: " + failure);
        }
        announceRename(player, playerFaction, oldName, newName);
        return new RenameResult(playerFaction, RenameResultState.SUCCESS);
    }

    private static final int DEFAULT_RENAME_COOLDOWN_SECONDS = 60;

    private static void refundIfPaid(RenameCharge wallet, Player player, boolean paid, double cost) {
        if (paid) {
            wallet.refund(player.getUniqueId(), cost);
        }
    }

    private static double renameCost() {
        MineClans plugin = MineClans.getInstance();
        return plugin == null || plugin.getConfigService() == null ? 0
                : plugin.getConfigService().getDouble("rename", "cost", 0);
    }

    private static long renameMillis(String key, int defaultSeconds) {
        MineClans plugin = MineClans.getInstance();
        double seconds = plugin == null || plugin.getConfigService() == null ? defaultSeconds
                : plugin.getConfigService().getDouble("rename", key, defaultSeconds);
        return (long) (Double.isNaN(seconds) || seconds < 0 ? defaultSeconds : seconds) * 1000L;
    }

    /** Tells every online member but the renamer, on each member's own thread, in that member's language. */
    private static void announceRename(Player renamer, Faction clan, String oldName, String newName) {
        for (UUID memberId : clan.getOnlineMembers()) {
            if (memberId.equals(renamer.getUniqueId())) {
                continue;
            }
            Player member = Bukkit.getPlayer(memberId);
            if (member == null) {
                continue;
            }
            MineClans.runForEntity(member, () -> ChatColors.sendMessage(member,
                    MineClans.getInstance().getMessages(member).getText("factions.rename.announce")
                            .replace("%old%", oldName).replace("%new%", newName)));
        }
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
