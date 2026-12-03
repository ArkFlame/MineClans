package com.arkflame.mineclans.listeners;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/**
 * Feeds quest progress and clan experience from mining and player kills. All
 * persistence happens inside the services on the database executor.
 */
public final class QuestListener implements Listener {
    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onBlockBreak(BlockBreakEvent event) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || !plugin.getQuestService().isEnabled() && !plugin.getClanLevelService().isEnabled()) {
            return;
        }
        Player player = event.getPlayer();
        FactionPlayer profile = plugin.getFactionPlayerManager().getIfCached(player.getUniqueId());
        if (profile == null) {
            return;
        }
        Faction faction = profile.getFactionIfCached();
        if (faction == null) {
            return;
        }
        plugin.getQuestService().addProgress(faction, "block-mine", 1);
        plugin.getClanLevelService().awardBlock(faction);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerDeath(PlayerDeathEvent event) {
        Player killed = event.getEntity();
        Player killer = killed.getKiller();
        if (killer == null) {
            return;
        }
        MineClans plugin = MineClans.getInstance();
        if (plugin == null) {
            return;
        }
        FactionPlayer profile = plugin.getFactionPlayerManager().getIfCached(killer.getUniqueId());
        if (profile == null) {
            return;
        }
        Faction faction = profile.getFactionIfCached();
        if (faction == null) {
            return;
        }
        plugin.getQuestService().addProgress(faction, "player-kill", 1);
        plugin.getClanLevelService().awardKill(faction);
    }
}
