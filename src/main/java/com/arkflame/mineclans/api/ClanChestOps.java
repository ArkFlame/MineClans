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
import com.arkflame.mineclans.providers.DatabaseExecutor.CheckedRunnable;
import java.util.concurrent.CompletableFuture;

/** Package-private delegate behind {@link MineClansAPI}; call through the facade. */
final class ClanChestOps {
    private final ApiContext ctx;
    /** Per-clan ordering of chest saves; retries transient SQL failures inside each clan's disband guard. */
    private final ChestSaveSequencer chestSaves;

    ClanChestOps(ApiContext ctx) {
        this.ctx = ctx;
        this.chestSaves = new ChestSaveSequencer(databaseLane(), this::writeIfLive);
    }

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

    /**
     * Releases the clan's chest claim and saves the page (when {@code data} is given). Saves for one clan run in
     * the order they were submitted; see {@link ChestSaveSequencer}. The claim is released only after the save
     * settles, so the next edit cannot start while an earlier page is still being written.
     */
    void endChestUpdate(Faction faction, int page, String data) {
        MineClans plugin = MineClans.getInstance();
        CheckedRunnable write = data == null ? null
                : () -> ctx.provider.getChestDAO().savePage(faction.getId(), page, data);
        chestSaves.submit(faction.getId(), write, (outcome, error) -> {
            boolean saved = outcome == ChestSaveSequencer.Outcome.SAVED;
            if (saved) ctx.redisProvider.endChestUpdate(faction, page);
            else ctx.redisProvider.endChestUpdate(faction, false);
            faction.setEditingChest(false);
            if (outcome == ChestSaveSequencer.Outcome.SKIPPED_DISBANDED) {
                plugin.getLogger().warning("MineClans discarded a chest edit: the clan no longer exists");
            }
            if (error != null) plugin.getLogger().log(java.util.logging.Level.WARNING, "MineClans chest save failed", error);
        });
    }

    /** Lane for chest saves: inline while shutdown runs, otherwise the database pool. */
    private ChestSaveSequencer.Lane databaseLane() {
        return new ChestSaveSequencer.Lane() {
            @Override
            public boolean shuttingDown() {
                return MineClans.getInstance().isDisabling();
            }

            @Override
            public CompletableFuture<Void> async(CheckedRunnable task) {
                return MineClans.getInstance().getDatabaseExecutor().runOrInlineWhenRefused(task);
            }

            @Override
            public CompletableFuture<Void> inline(CheckedRunnable task) {
                return MineClans.getInstance().getDatabaseExecutor().runInline(task);
            }
        };
    }

    /**
     * Runs one guarded write for a clan. Returns false when the clan was disbanded and the write was skipped;
     * a failure from the write itself is rethrown after the guard is released.
     */
    private boolean writeIfLive(java.util.UUID clan, CheckedRunnable write) throws Exception {
        Exception[] failure = {null};
        boolean live = MineClans.getInstance().getDisbandTombstones().writeIfLive(clan, () -> {
            try {
                write.run();
            } catch (Exception error) {
                failure[0] = error;
            }
        });
        if (failure[0] != null) {
            throw failure[0];
        }
        return live;
    }
}
