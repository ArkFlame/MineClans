package com.arkflame.mineclans.listeners;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/**
 * Feeds quest progress and clan experience from mining and player kills. All
 * persistence happens inside the services on the database executor.
 */
public final class QuestListener implements Listener {
    private static final int PLACED_LIMIT = 20000;
    /** Recently placed blocks, so place-and-break farming earns no progress. Synchronized for Folia region threads. */
    private final java.util.Set<String> placed = java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(
            new java.util.LinkedHashMap<String, Boolean>() {
                @Override
                protected boolean removeEldestEntry(java.util.Map.Entry<String, Boolean> eldest) {
                    return size() > PLACED_LIMIT;
                }
            }));

    private static final long KILL_COOLDOWN_MILLIS = 10 * 60_000L;
    /** killer:victim -> last counted kill, so repeat-killing one victim does not farm progress. */
    private final java.util.Map<String, Long> recentKills = new java.util.concurrent.ConcurrentHashMap<>();

    private static String keyOf(org.bukkit.block.Block block) {
        return block.getWorld().getName() + ":" + block.getX() + ":" + block.getY() + ":" + block.getZ();
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onBlockPlace(BlockPlaceEvent event) {
        placed.add(keyOf(event.getBlockPlaced()));
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onBlockBreak(BlockBreakEvent event) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || !plugin.getQuestService().isEnabled() && !plugin.getClanLevelService().isEnabled()) {
            return;
        }
        if (placed.remove(keyOf(event.getBlock()))) {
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
        FactionPlayer victim = plugin.getFactionPlayerManager().getIfCached(killed.getUniqueId());
        if (killer.equals(killed) || victim != null && faction.equals(victim.getFactionIfCached())) {
            return;
        }
        long now = System.currentTimeMillis();
        if (recentKills.size() > 5000) {
            recentKills.values().removeIf(time -> now - time > KILL_COOLDOWN_MILLIS);
        }
        Long previous = recentKills.put(killer.getUniqueId() + ":" + killed.getUniqueId(), now);
        if (previous != null && now - previous < KILL_COOLDOWN_MILLIS) {
            recentKills.put(killer.getUniqueId() + ":" + killed.getUniqueId(), previous);
            return;
        }
        plugin.getQuestService().addProgress(faction, "player-kill", 1);
        plugin.getClanLevelService().awardKill(faction);
    }
}
