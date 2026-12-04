package com.arkflame.mineclans.listeners;

import org.bukkit.Location;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerFishEvent;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.events.BloodbathSettings;
import com.arkflame.mineclans.events.ClanEvent;
import com.arkflame.mineclans.radar.RadarRules;
import com.arkflame.mineclans.radar.RadarService;
import com.arkflame.mineclans.radar.RadarSnapshot;
import com.arkflame.mineclans.models.FactionPlayer;

import org.bukkit.entity.Player;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Monster;

public class ClanEventListener implements Listener {

    @EventHandler(ignoreCancelled = true)
    public void onPlayerDeath(PlayerDeathEvent event) {
        final Player player = event.getEntity();
        final Player killer = player.getKiller(); // MUST capture on main thread
        final MineClans plugin = MineClans.getInstance();
        final ClanEvent currentEvent = plugin.getAPI().getCurrentEvent(); // Capture on main thread
        // The victim's own location is read on the victim's thread. The killer may be in another region, so its
        // position comes from the radar snapshot that the killer's own thread wrote; no live cross-region read.
        final RadarSnapshot killerAt = killer == null || currentEvent == null
                ? null : RadarService.getInstance().snapshotOf(killer.getUniqueId());
        final boolean revealed = isRevealed(currentEvent, killerAt, player.getLocation());

        MineClans.runAsync(() -> {
            // Database operation
            plugin.getAPI().addDeath(player);

            if (killer != null && currentEvent != null) {
                // Load data (Assuming this involves DB lookup)
                FactionPlayer factionPlayer = plugin.getAPI().getFactionPlayer(player);
                FactionPlayer killerPlayer = plugin.getAPI().getFactionPlayer(killer);

                // Switch back to the owning entity region to trigger event logic
                MineClans.runForEntity(player, () -> {
                    if (factionPlayer != null) {
                        currentEvent.onFactionKill(factionPlayer);
                        currentEvent.onBloodbathKill(killerPlayer, factionPlayer, revealed, System.currentTimeMillis());
                    }
                });
            }
        });
    }

    /**
     * True when a Bloodbath is running and the killer's snapshot and the victim's live position satisfy the reveal rule
     * (same world, in radius, or reveal-all). A missing killer snapshot counts as not revealed.
     */
    static boolean isRevealed(ClanEvent event, RadarSnapshot killer, Location victim) {
        if (event == null || !event.isBloodbath() || killer == null || victim == null) {
            return false;
        }
        if (victim.getWorld() == null || !victim.getWorld().getUID().equals(killer.getWorldId())) {
            return false;
        }
        BloodbathSettings settings = event.getConfig().getBloodbath();
        if (settings.isRevealAll()) {
            return true;
        }
        return RadarRules.inRadius(killer.getX() - victim.getX(), killer.getY() - victim.getY(),
                killer.getZ() - victim.getZ(), settings.getRevealRadius());
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        MineClans plugin = MineClans.getInstance();
        ClanEvent currentEvent = plugin.getAPI().getCurrentEvent();
        
        if (currentEvent != null) {
            FactionPlayer factionPlayer = plugin.getAPI().getFactionPlayer(player);
            if (factionPlayer != null) {
                currentEvent.onBlockBreak(event.getBlock(), factionPlayer);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityDeath(EntityDeathEvent event) {
        if (event.getEntity() instanceof Monster) {
            Monster monster = (Monster) event.getEntity();
            Player killer = monster.getKiller();
            
            if (killer != null) {
                MineClans plugin = MineClans.getInstance();
                ClanEvent currentEvent = plugin.getAPI().getCurrentEvent();
                if (currentEvent != null) {
                    FactionPlayer factionPlayer = plugin.getAPI().getFactionPlayer(killer);
                    if (factionPlayer != null) {
                        currentEvent.onMonsterKill(factionPlayer);
                    }
                }
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerFish(PlayerFishEvent event) {
        if (event.getCaught() == null) return; // Didn't catch anything

        Player player = event.getPlayer();
        MineClans plugin = MineClans.getInstance();
        ClanEvent currentEvent = plugin.getAPI().getCurrentEvent();
        
        if (currentEvent != null) {
            FactionPlayer factionPlayer = plugin.getAPI().getFactionPlayer(player);
            if (factionPlayer != null) {
                currentEvent.onFishingFrenzy(factionPlayer, 1);
            }
        }
    }
}
