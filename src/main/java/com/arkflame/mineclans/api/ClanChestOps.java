package com.arkflame.mineclans.api;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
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
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** Package-private delegate behind {@link MineClansAPI}; call through the facade. */
final class ClanChestOps {
    private final ApiContext ctx;
    /** Per-clan ordering of chest saves; retries transient SQL failures inside each clan's disband guard. */
    private final ChestSaveSequencer chestSaves;
    /** Pages whose save failed after all retries; saved again on later chest activity. */
    private final ParkedChestPages parked = new ParkedChestPages();
    /** Makes the loud "page held in memory" log fire once per process. */
    private final AtomicBoolean heldOnce = new AtomicBoolean(false);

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

        retryParkedPages();
        try {
            FactionChestPage.open(player, faction, 0);
            return new OpenChestResult(OpenChestResultType.SUCCESS, faction, factionPlayer);
        } catch (Exception e) {
            e.printStackTrace();
            return new OpenChestResult(OpenChestResultType.ERROR, faction, factionPlayer);
        }
    }

    boolean startChestUpdate(Faction faction) {
        retryParkedPages();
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
        UUID clan = faction.getId();
        if (data != null) {
            // This edit is newer than any page held for the same slot; the sequencer runs it after any queued retry.
            parked.supersede(clan, page);
        }
        CheckedRunnable write = data == null ? null : pageWrite(clan, page, data);
        chestSaves.submit(clan, write, (outcome, error) -> {
            boolean saved = outcome == ChestSaveSequencer.Outcome.SAVED;
            if (saved) ctx.redisProvider.endChestUpdate(faction, page);
            else ctx.redisProvider.endChestUpdate(faction, false);
            faction.setEditingChest(false);
            if (outcome == ChestSaveSequencer.Outcome.SKIPPED_DISBANDED) {
                plugin.getLogger().warning("MineClans discarded a chest edit: the clan no longer exists");
            }
            if (outcome == ChestSaveSequencer.Outcome.FAILED && data != null) {
                // Keep the edit in memory rather than dropping it; it is saved again on the next chest activity.
                parked.park(faction, page, data);
                if (heldOnce.compareAndSet(false, true)) {
                    plugin.getLogger().severe("MineClans could not save chest page " + page + " of clan "
                            + clan + " (" + faction.getName() + ") after all retries. The edit is held in memory and "
                            + "saved again on the next chest activity; it is lost if the server restarts first. "
                            + "Further failures are held silently; the clan id above names the affected chest.");
                }
            }
            if (error != null) plugin.getLogger().log(java.util.logging.Level.WARNING, "MineClans chest save failed", error);
        });
        retryParkedPages();
    }

    private CheckedRunnable pageWrite(UUID clan, int page, String data) {
        return () -> ctx.provider.getChestDAO().savePage(clan, page, data);
    }

    /** Submits one save for every held page that has no retry queued yet. Runs on each chest open, edit and close. */
    private void retryParkedPages() {
        for (ParkedChestPages.Entry entry : parked.snapshot()) {
            if (!parked.beginRetry(entry.clan, entry.page)) continue;
            chestSaves.submit(entry.clan, pageWrite(entry.clan, entry.page, entry.data), (outcome, error) -> {
                parked.endRetry(entry.clan, entry.page);
                if (outcome == ChestSaveSequencer.Outcome.SAVED
                        || outcome == ChestSaveSequencer.Outcome.SKIPPED_DISBANDED) {
                    // Saved, or the clan is gone and the page can never be written: either way it is no longer held.
                    parked.saved(entry.clan, entry.page, entry.data);
                }
                if (outcome == ChestSaveSequencer.Outcome.SAVED) {
                    // The original save published its refresh only on success; a retry must do the same so other
                    // servers reload the page they now have stale.
                    ctx.redisProvider.endChestUpdate(entry.faction, entry.page);
                }
            });
        }
    }

    /**
     * Single daemon thread that only waits out chest save retry delays. It never runs a database write
     * itself: each retry is handed back to the database lane when its delay ends.
     */
    private static final ScheduledExecutorService RETRY_TIMER = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "MineClans-ChestSaveRetry");
        thread.setDaemon(true);
        return thread;
    });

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

            @Override
            public void after(long delayMillis, Runnable task) {
                RETRY_TIMER.schedule(task, delayMillis, TimeUnit.MILLISECONDS);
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
