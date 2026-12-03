package com.arkflame.mineclans.features;

import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityExplodeEvent;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;

public final class ClaimFlagsFeature extends FeatureCommand implements Listener {
    private enum Flag { PVP, EXPLOSIONS, MOBS }

    private final Map<UUID, Set<Flag>> denied = new ConcurrentHashMap<>();
    private volatile boolean ready;

    public ClaimFlagsFeature(MineClans plugin) {
        super(plugin, "claimflags", "claim-flags");
    }

    static boolean blocked(boolean ready, boolean denied) {
        return !ready || denied;
    }

    public void load() {
        plugin.getDatabaseExecutor().run(() -> {
            dao().loadFeatures(feature, (id, key) ->
                    denied.computeIfAbsent(id, ignored -> ConcurrentHashMap.newKeySet()).add(Flag.valueOf(key)));
            ready = true;
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.SEVERE, "MineClans could not load claim flags", error);
            return null;
        });
    }

    public void refresh(UUID id) {
        if (enabled()) {
            plugin.getDatabaseExecutor().run(() -> reload(id)).exceptionally(error -> {
                plugin.getLogger().log(Level.WARNING, "MineClans could not refresh claim flags", error);
                return null;
            });
        }
    }

    /** Drops the cached flags of a disbanded faction; its claims are gone, so nothing else would remove them. */
    public void forgetFaction(UUID factionId) {
        if (factionId != null) {
            denied.remove(factionId);
        }
    }

    private void reload(UUID id) {
        Set<Flag> flags = EnumSet.noneOf(Flag.class);
        dao().getFeatures(id, feature).keySet().forEach(key -> flags.add(Flag.valueOf(key)));
        if (flags.isEmpty()) {
            denied.remove(id);
        } else {
            denied.put(id, flags);
        }
    }

    @Override
    public void execute(Player player, String[] args) {
        if (args.length == 0) {
            Faction own = faction(player, false);
            if (own != null) {
                Set<Flag> flags = denied.getOrDefault(own.getId(), Collections.emptySet());
                for (Flag flag : Flag.values()) {
                    send(player, blocked(ready, flags.contains(flag)) ? "claim-flags.deny" : "claim-flags.allow",
                            "%flag%", flag.name().toLowerCase(Locale.ROOT));
                }
            }
            return;
        }
        Flag flag;
        try {
            flag = Flag.valueOf(args[0].toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            send(player, "claim-flags.usage");
            return;
        }
        if (args.length != 2 || !("allow".equalsIgnoreCase(args[1]) || "deny".equalsIgnoreCase(args[1]))) {
            send(player, "claim-flags.usage");
            return;
        }
        Faction own = faction(player, true);
        if (own != null) {
            UUID id = own.getId();
            boolean block = "deny".equalsIgnoreCase(args[1]);
            guardedWrite(player, id, () -> {
                dao().setFeature(id, feature, flag.name(), block ? "deny" : null);
                reload(id);
                plugin.getRedisProvider().publishUpdate("faction", id, "refreshClaimFlags");
                return block;
            }, value -> send(player, value ? "claim-flags.deny" : "claim-flags.allow",
                    "%flag%", flag.name().toLowerCase(Locale.ROOT)));
        }
    }

    @Override
    public List<String> complete(Player player, String[] args) {
        if (args.length == 1) {
            return Arrays.asList("pvp", "explosions", "mobs");
        }
        return args.length == 2 ? Arrays.asList("allow", "deny") : Collections.emptyList();
    }

    private boolean blocked(ChunkCoordinate claim, Flag flag) {
        return claim != null && blocked(ready,
                denied.getOrDefault(claim.getFactionId(), Collections.emptySet()).contains(flag));
    }

    private boolean blocked(Location location, Flag flag) {
        return blocked(plugin.getClaimedChunks().getChunkAt(location.getBlockX() >> 4,
                location.getBlockZ() >> 4, location.getWorld().getName()), flag);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageByEntityEvent event) {
        if (event.getEntity() instanceof Player && (event.getDamager() instanceof Player
                || (event.getDamager() instanceof Projectile && ((Projectile) event.getDamager()).getShooter() instanceof Player))
                && blocked(event.getEntity().getLocation(), Flag.PVP)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent event) {
        if (blocked(event.getLocation(), Flag.MOBS)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(block -> blocked(plugin.getClaimedChunks().getChunkAt(block), Flag.EXPLOSIONS));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(block -> blocked(plugin.getClaimedChunks().getChunkAt(block), Flag.EXPLOSIONS));
    }
}
