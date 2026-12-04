package com.arkflame.mineclans.listeners;

import java.util.Date;
import java.util.UUID;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;


import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.HomeResult;
import com.arkflame.mineclans.buff.ActiveBuff;
import com.arkflame.mineclans.managers.FactionPlayerManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.utils.LocationData;

public class PlayerJoinListener implements Listener {
    /** Longest the login thread waits for a clan player preload before letting the login continue. */
    static final long PRELOAD_WAIT_SECONDS = 10L;

    private final FactionPlayerManager factionPlayerManager;

    public PlayerJoinListener(FactionPlayerManager factionPlayerManager) {
        this.factionPlayerManager = factionPlayerManager;
    }

    @EventHandler
    public void onAsyncPlayerPreLogin(AsyncPlayerPreLoginEvent event) {
        UUID id = event.getUniqueId();
        String name = event.getName();
        // This runs on the login thread. The wait is bounded so a stalled database cannot hold logins open; a preload
        // that misses the bound keeps running in the background and the join handler loads the record as usual.
        try {
            factionPlayerManager.preloadAsync(id).get(PRELOAD_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException timeout) {
            MineClans.getInstance().getLogger().warning("Clan player preload for " + id + " (" + name
                    + ") is still running after " + PRELOAD_WAIT_SECONDS + "s; login continues.");
        } catch (ExecutionException exception) {
            Throwable cause = exception.getCause() != null ? exception.getCause() : exception;
            MineClans.getInstance().getLogger().log(Level.WARNING,
                    "Failed to preload clan player for " + id + " (" + name + ")", cause);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlayerJoin(final PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID id = player.getUniqueId();
        String name = player.getName();
        MineClans mineClans = MineClans.getInstance();
        factionPlayerManager.markOnline(id);
        mineClans.getLanguages().detect(player);
        if (mineClans.getLanguages().shouldDetect()) {
            MineClans.runForEntityLater(player, () -> {
                if (player.isOnline()) mineClans.getLanguages().detect(player);
            }, 20L);
        }

        factionPlayerManager.preloadAsync(id).whenComplete((factionPlayer, throwable) -> {
            if (throwable != null) {
                Throwable cause = throwable instanceof CompletionException && throwable.getCause() != null
                        ? throwable.getCause()
                        : throwable;
                mineClans.getLogger().log(Level.WARNING,
                        "Failed to preload clan player for " + id + " (" + name + ")", cause);
                return;
            }

            Faction faction = factionPlayer.getFactionIfCached();
            MineClans.runForEntity(player, () -> {
                if (!player.isOnline() || factionPlayerManager.getIfCached(id) != factionPlayer) {
                    return;
                }
                Date now = new Date();
                if (factionPlayer.getJoinDate() == null) {
                    factionPlayer.setJoinDate(now);
                }
                factionPlayer.setLastActive(now);
                factionPlayerManager.updateName(id, name);
                applyJoinState(player, mineClans, factionPlayer, faction);
                if (faction != null) {
                    // A no-op unless achievements.yml turns rewards on; then it checks the clan's newly reached tiers.
                    mineClans.getAchievementRewards().evaluate(faction);
                }
                // Off unless login-streak.yml enables it; the check itself runs on the database lane.
                mineClans.getLoginStreak().onJoin(player);
            });
        });
    }

    private void applyJoinState(Player player, MineClans mineClans, FactionPlayer factionPlayer, Faction faction) {
        if (!player.isOnline() || faction == null) {
            return;
        }

        Location rallyPoint = faction.getRallyPoint();
        if (rallyPoint != null) {
            mineClans.getProtocolLibHook().showFakeBeacon(player, rallyPoint);
        }

        if (factionPlayer.updateMaxPower()) {
            // The clan power cap is derived from member caps, so invalidate it.
            faction.invalidateMaxPower();
            factionPlayerManager.saveAsync(factionPlayer).whenComplete((ignored, throwable) -> {
                if (throwable != null) {
                    Throwable cause = throwable instanceof CompletionException && throwable.getCause() != null
                            ? throwable.getCause()
                            : throwable;
                    mineClans.getLogger().log(Level.WARNING,
                            "Failed to save clan player for " + factionPlayer.getPlayerId(), cause);
                }
            });
        }

        // Update Buffs
        if (player.isOnline()) {
            for (ActiveBuff activeBuff : faction.getBuffs()) {
                activeBuff.giveEffectToPlayer(player);
            }
        }
        // Show faction announcement
        ConfigWrapper messages = mineClans.getMessages(player);
        String announcement = faction.getAnnouncement();
        if (announcement != null) {
            String joinAnnouncementMessage = messages.getText("factions.announcement.join");
            ChatColors.sendMessage(player,
                    joinAnnouncementMessage.replace("%announcement%", announcement));
        }
        // Recent clan chat, if chat-history.yml is on (in-memory lines only; a no-op when off or empty)
        mineClans.getFactionManager().replayClanChat(player, faction);
        // Teleport to home
        if (factionPlayer.shouldTeleportHome() && player.isOnline()) {
            HomeResult homeResult = mineClans.getAPI().getHome(player);
            LocationData homeLocation = homeResult.getHomeLocation();
            if (homeLocation != null) {
                com.arkflame.mineclans.modernlib.utils.Players.teleport(player, homeLocation.getLocation());
            }
        }
    }
}
