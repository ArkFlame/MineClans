package com.arkflame.mineclans.listeners;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.managers.ChatSpyManager;
import com.arkflame.mineclans.managers.FactionPlayerManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

public class PlayerQuitListener implements Listener {
    private final FactionPlayerManager factionPlayerManager;
    private final QuitCleanup cleanup;

    public PlayerQuitListener(FactionPlayerManager factionPlayerManager) {
        this.factionPlayerManager = factionPlayerManager;
        this.cleanup = new QuitCleanup(new PluginQuitHost());
    }

    @EventHandler
    public void onPlayerQuit(final PlayerQuitEvent event) {
        Player player = event.getPlayer();
        cleanup.run(player.getUniqueId(), player);
    }

    /** Delegates each quit step to the running plugin, reading the plugin state at call time. */
    private final class PluginQuitHost implements QuitCleanupHost {

        @Override
        public void stopBorders(Player player) {
            MineClans plugin = MineClans.getInstance();
            if (plugin.getBorders() != null) {
                plugin.getBorders().quit(player);
            }
        }

        @Override
        public void stopGlow(Player player) {
            MineClans plugin = MineClans.getInstance();
            if (plugin.getGlow() != null) {
                plugin.getGlow().quit(player);
            }
        }

        @Override
        public void cancelTeleport(Player player) {
            MineClans.getInstance().getTeleportScheduler().cancelTeleport(player);
        }

        @Override
        public void hideHolograms(Player player) {
            MineClans plugin = MineClans.getInstance();
            if (plugin.getHolograms() != null) {
                plugin.getHolograms().hide(player);
            }
        }

        @Override
        public void forgetLanguage(Player player) {
            MineClans.getInstance().getLanguages().forget(player);
        }

        @Override
        public void forgetRadar(UUID playerId) {
            com.arkflame.mineclans.radar.RadarService.getInstance().forget(playerId);
        }

        @Override
        public void forgetChatSpy(UUID playerId) {
            ChatSpyManager.getInstance().forget(playerId);
        }

        @Override
        public void cancelBankPrompt(UUID playerId) {
            FactionPlayer cached = factionPlayerManager.getIfCached(playerId);
            if (cached != null) {
                cached.cancelEnteringAmount();
            }
        }

        @Override
        public boolean hasCachedFaction(UUID playerId) {
            return cachedFaction(playerId) != null;
        }

        @Override
        public boolean hasRallyPoint(UUID playerId) {
            Faction faction = cachedFaction(playerId);
            return faction != null && faction.getRallyPoint() != null;
        }

        @Override
        public void removeFakeBeacon(Player player) {
            MineClans.getInstance().getProtocolLibHook().removeFakeBeacon(player);
        }

        @Override
        public void removeFactionEffects(Player player) {
            Faction faction = cachedFaction(player.getUniqueId());
            if (faction != null) {
                faction.removeEffects(player);
            }
        }

        @Override
        public CompletableFuture<?> saveOnQuit(UUID playerId) {
            return factionPlayerManager.saveOnQuit(playerId);
        }

        @Override
        public void reportSaveFailure(UUID playerId, Throwable error) {
            MineClans.getInstance().getLogger().log(Level.WARNING,
                    "Failed to save departing player " + playerId, error);
        }

        private Faction cachedFaction(UUID playerId) {
            FactionPlayer factionPlayer = factionPlayerManager.getIfCached(playerId);
            return factionPlayer != null ? factionPlayer.getFaction() : null;
        }
    }
}
