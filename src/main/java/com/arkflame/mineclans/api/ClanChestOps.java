package com.arkflame.mineclans.api;

import java.util.logging.Level;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.menus.FactionChestPage;
import com.arkflame.mineclans.api.results.OpenChestResult;
import com.arkflame.mineclans.api.results.OpenChestResult.OpenChestResultType;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.utils.RetryPolicy;
import com.arkflame.mineclans.providers.DatabaseExecutor.CheckedRunnable;
import java.util.concurrent.CompletableFuture;

/** Package-private delegate behind {@link MineClansAPI}; call through the facade. */
final class ClanChestOps {
    private final ApiContext ctx;

    ClanChestOps(ApiContext ctx) {
        this.ctx = ctx;
    }

    /** Chest saves run on the database thread; retry transient SQL failures a few times with backoff. */
    static final int CHEST_SAVE_ATTEMPTS = 4;
    static final long CHEST_SAVE_BACKOFF_MILLIS = 200L;
    static final long CHEST_SAVE_MAX_BACKOFF_MILLIS = 2000L;

    OpenChestResult openChest(Player player) {
        FactionPlayer factionPlayer = ctx.getFactionPlayer(player);
        Faction faction = factionPlayer == null ? null : factionPlayer.getFaction();
        if (faction == null) {
            return new OpenChestResult(OpenChestResultType.NOT_IN_FACTION, faction, factionPlayer);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.MEMBER)) {
            return new OpenChestResult(OpenChestResultType.NO_PERMISSION, faction, factionPlayer);
        }

        try {
            FactionChestPage.open(player, faction, 0);
            return new OpenChestResult(OpenChestResultType.SUCCESS, faction, factionPlayer);
        } catch (Exception e) {
            e.printStackTrace();
            return new OpenChestResult(OpenChestResultType.ERROR, faction, factionPlayer);
        }
    }

    boolean startChestUpdate(Faction faction) {
        synchronized (faction) {
            if (faction.isEditingChest()) return false;
            faction.setEditingChest(true);
            faction.setReceivedSubDuringUpdate(false);
        }
        try {
            ctx.redisProvider.startChestUpdate(faction);
            if (!faction.isReceivedSubDuringUpdate()) return true;
            // Another server is editing this chest: release our claim, otherwise the chest stays locked.
            faction.setEditingChest(false);
            return false;
        } catch (RuntimeException error) {
            faction.setEditingChest(false);
            throw error;
        }
    }

    void endChestUpdate(Faction faction, int page, String data) {
        MineClans plugin = MineClans.getInstance();
        CheckedRunnable save = () -> writeChestEdit(faction, page, data);
        CompletableFuture<Void> outcome;
        try {
            // While onDisable runs, save inline on the calling thread (bounded by the retry policy)
            // instead of queueing behind an executor that is about to stop.
            outcome = plugin.isDisabling()
                    ? plugin.getDatabaseExecutor().runInline(save)
                    : plugin.getDatabaseExecutor().runOrInlineWhenRefused(save);
        } catch (RuntimeException error) {
            faction.setEditingChest(false);
            throw error;
        }
        outcome.whenComplete((ignored, error) -> {
            faction.setEditingChest(false);
            if (error != null) plugin.getLogger().log(java.util.logging.Level.WARNING, "MineClans chest save failed", error);
        });
    }

    /**
     * Saves one chest page unless the clan is being disbanded. Returns false when the save was skipped,
     * so the caller can report that the chest edit was not stored.
     */
    private boolean writeChestEdit(Faction faction, int page, String data) throws Exception {
        boolean saved = false;
        boolean live = true;
        try {
            if (data != null) {
                Exception[] failure = {null};
                live = MineClans.getInstance().getDisbandTombstones().writeIfLive(faction.getId(), () -> {
                    try {
                        RetryPolicy.run(CHEST_SAVE_ATTEMPTS, CHEST_SAVE_BACKOFF_MILLIS, CHEST_SAVE_MAX_BACKOFF_MILLIS,
                                RetryPolicy::sleep, () -> {
                                    ctx.provider.getChestDAO().savePage(faction.getId(), page, data);
                                    return null;
                                });
                    } catch (Exception error) {
                        failure[0] = error;
                    }
                });
                if (failure[0] != null) {
                    throw failure[0];
                }
                saved = live;
                if (!live) {
                    MineClans.getInstance().getLogger().warning(
                            "MineClans discarded a chest edit: the clan no longer exists");
                }
            }
        } finally {
            if (saved) ctx.redisProvider.endChestUpdate(faction, page);
            else ctx.redisProvider.endChestUpdate(faction, false);
        }
        return live;
    }

}
