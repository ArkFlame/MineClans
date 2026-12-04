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
        // Locations are read here on the death thread; the async block must not touch another entity's position.
        final boolean revealed = killer != null && isRevealed(currentEvent, killer.getLocation(), player.getLocation());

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

    /** True when a Bloodbath is running and the two positions are within its reveal rule (same world, in radius). */
    static boolean isRevealed(ClanEvent event, Location killer, Location victim) {
        if (event == null || !event.isBloodbath() || killer == null || victim == null) {
            return false;
        }
        if (killer.getWorld() == null || !killer.getWorld().equals(victim.getWorld())) {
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
