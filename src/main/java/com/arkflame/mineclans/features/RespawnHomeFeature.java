package com.arkflame.mineclans.features;

import java.lang.reflect.Method;
import java.util.Objects;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerRespawnEvent;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.utils.LocationData;

/**
 * Respawn at the clan home (respawn-home.yml, off by default). A player keeps their own bed or respawn anchor, and a
 * clan home on another server or in an unloaded world is ignored, so the normal respawn applies there.
 *
 * <p>Runs on the dying player's thread. It reads the clan from the cache only and never loads from the database.
 * {@code isAnchorSpawn} is looked up by reflection because it exists only from 1.16, and this plugin still supports 1.8.
 */
public final class RespawnHomeFeature implements Listener {
    public static final String FEATURE = "respawn-home";

    private static final Method IS_ANCHOR_SPAWN = findIsAnchorSpawn();

    private final MineClans plugin;

    public RespawnHomeFeature(MineClans plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onRespawn(PlayerRespawnEvent event) {
        if (plugin.getConfigService() == null || !plugin.getConfigService().isEnabled(FEATURE)) {
            return;
        }
        Player player = event.getPlayer();
        boolean ownSpawnPoint = event.isBedSpawn() || isAnchorSpawn(event);
        FactionPlayer factionPlayer = plugin.getFactionPlayerManager().getIfCached(player.getUniqueId());
        Faction clan = factionPlayer == null ? null : factionPlayer.getFactionIfCached();
        LocationData home = clan == null ? null : clan.getHome();
        boolean hasHome = home != null;
        boolean homeOnThisServer = hasHome && Objects.equals(home.getServerName(), MineClans.getServerId());
        Location target = homeOnThisServer ? home.getLocation() : null;
        if (RespawnHomeRules.useClanHome(true, ownSpawnPoint, hasHome, homeOnThisServer, target != null)) {
            event.setRespawnLocation(target);
        }
    }

    private static boolean isAnchorSpawn(PlayerRespawnEvent event) {
        if (IS_ANCHOR_SPAWN == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(IS_ANCHOR_SPAWN.invoke(event));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    private static Method findIsAnchorSpawn() {
        try {
            return PlayerRespawnEvent.class.getMethod("isAnchorSpawn");
        } catch (NoSuchMethodException e) {
            return null;
        }
    }
}
