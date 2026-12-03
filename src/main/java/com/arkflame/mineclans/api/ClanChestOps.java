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
        try {
            plugin.getDatabaseExecutor().run(() -> {
                boolean saved = false;
                try {
                    if (data != null) {
                        RetryPolicy.run(CHEST_SAVE_ATTEMPTS, CHEST_SAVE_BACKOFF_MILLIS, CHEST_SAVE_MAX_BACKOFF_MILLIS,
                                RetryPolicy::sleep, () -> {
                                    ctx.provider.getChestDAO().savePage(faction.getId(), page, data);
                                    return null;
                                });
                        saved = true;
                    }
                } finally {
                    if (saved) ctx.redisProvider.endChestUpdate(faction, page);
                    else ctx.redisProvider.endChestUpdate(faction, false);
                }
            }).whenComplete((ignored, error) -> {
                faction.setEditingChest(false);
                if (error != null) plugin.getLogger().log(java.util.logging.Level.WARNING, "MineClans chest save failed", error);
            });
        } catch (RuntimeException error) {
            // The executor refused the job: free the chest so later edits are not locked out forever.
            faction.setEditingChest(false);
            throw error;
        }
    }

}
