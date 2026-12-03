package com.arkflame.mineclans.effects;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;

/**
 * Shows clan members and allies with a glowing outline. This is packet-only:
 * without PacketEvents the service stays inactive, it never falls back to the
 * Bukkit glowing effect because that would be visible to everyone.
 */
public final class GlowService {
    public static final String FEATURE = "glow";
    private static final long TASK_PERIOD_TICKS = 20L;
    private static final int OUTLINE_TICKS = 60;

    private final Plugin plugin;
    private final boolean enabled;
    private final boolean members;
    private final boolean allies;
    private final GlowRenderer renderer;
    private final Map<UUID, Map<UUID, Long>> applied = new ConcurrentHashMap<>();
    private volatile ScheduledTaskHandle task;

    public GlowService(Plugin plugin) {
        this.plugin = plugin;
        ConfigurationSection config = new ConfigWrapper(plugin, FEATURE + ".yml").saveDefault().load().getConfig();
        enabled = config.getBoolean("enabled", true);
        members = config.getBoolean("members", true);
        allies = config.getBoolean("allies", true);
        renderer = enabled && BorderService.hasPacketEvents(plugin)
                ? BorderService.instantiateGlow("com.arkflame.mineclans.effects.PacketGlowRenderer")
                : null;
    }

    public boolean isEnabled() {
        return enabled && renderer != null;
    }

    public void start() {
        if (!isEnabled() || plugin == null || MineClans.scheduler() == null) {
            return;
        }
        task = MineClans.scheduler().runTaskTimer(this::tick, TASK_PERIOD_TICKS, TASK_PERIOD_TICKS);
    }

    private void tick() {
        if (!isEnabled()) {
            return;
        }
        for (Player viewer : plugin.getServer().getOnlinePlayers()) {
            MineClans.runForEntity(viewer, () -> {
                if (viewer.isOnline()) {
                    update(viewer);
                }
            });
        }
    }

    private void update(Player viewer) {
        Faction own = faction(viewer);
        Map<UUID, Long> seen = applied.computeIfAbsent(viewer.getUniqueId(), id -> new ConcurrentHashMap<>());
        long now = System.currentTimeMillis();
        for (Player target : plugin.getServer().getOnlinePlayers()) {
            if (target.equals(viewer)) {
                continue;
            }
            if (!sameWorld(viewer, target)) {
                continue;
            }
            if (!outline(own, faction(target))) {
                continue;
            }
            Long last = seen.get(target.getUniqueId());
            if (last != null && now - last < OUTLINE_TICKS * 50L) {
                continue;
            }
            try {
                renderer.glow(viewer, target, OUTLINE_TICKS);
                seen.put(target.getUniqueId(), now);
            } catch (RuntimeException | LinkageError error) {
                plugin.getLogger().log(Level.FINE, "Could not apply claim glow", error);
            }
        }
    }

    private static boolean sameWorld(Player viewer, Player target) {
        return viewer.getWorld() != null && viewer.getWorld().equals(target.getWorld());
    }

    private boolean outline(Faction viewerFaction, Faction targetFaction) {
        if (viewerFaction == null || targetFaction == null) {
            return false;
        }
        if (viewerFaction.getId().equals(targetFaction.getId())) {
            return members;
        }
        if (!allies) {
            return false;
        }
        RelationType relation = MineClans.getInstance().getFactionManager()
                .getEffectiveRelation(viewerFaction, targetFaction);
        return relation == RelationType.ALLY;
    }

    private static Faction faction(Player player) {
        if (player == null || MineClans.getInstance() == null
                || MineClans.getInstance().getFactionPlayerManager() == null) {
            return null;
        }
        FactionPlayer factionPlayer = MineClans.getInstance().getFactionPlayerManager()
                .getIfCached(player.getUniqueId());
        return factionPlayer == null ? null : factionPlayer.getFactionIfCached();
    }

    public void quit(Player player) {
        applied.remove(player.getUniqueId());
    }

    public void shutdown() {
        ScheduledTaskHandle running = task;
        task = null;
        if (running != null) {
            running.cancel();
        }
        applied.clear();
        if (renderer != null) {
            try {
                renderer.shutdown();
            } catch (RuntimeException | LinkageError error) {
                plugin.getLogger().log(Level.FINE, "Could not shut down claim glow", error);
            }
        }
    }
}
