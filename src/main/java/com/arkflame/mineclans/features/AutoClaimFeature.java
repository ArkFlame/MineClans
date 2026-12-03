package com.arkflame.mineclans.features;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.ClaimResult;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/**
 * /f autoclaim and /f autounclaim. Toggles are persisted per player through the
 * marker preference table and applied whenever the player enters a new chunk.
 */
public final class AutoClaimFeature extends FeatureCommand implements Listener {
    private enum Mode { CLAIM, UNCLAIM }

    private static final String AUTO_CLAIM = "autoclaim";
    private static final String AUTO_UNCLAIM = "autounclaim";

    private final Map<UUID, Set<Mode>> toggles = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    public AutoClaimFeature(MineClans plugin) {
        super(plugin, "autoclaim", "autoclaim");
    }

    public static void toggle(Player player, boolean unclaim) {
        AutoClaimFeature feature = MineClans.getInstance().getAutoClaim();
        if (feature == null) {
            feature = new AutoClaimFeature(MineClans.getInstance());
        }
        feature.execute(player, unclaim ? new String[] {"autounclaim"} : new String[0]);
    }

    @Override
    public void execute(Player player, String[] args) {
        String action = args.length == 0 ? AUTO_CLAIM : args[0].toLowerCase(Locale.ROOT);
        Mode mode;
        if (AUTO_CLAIM.equals(action)) {
            mode = Mode.CLAIM;
        } else if (AUTO_UNCLAIM.equals(action)) {
            mode = Mode.UNCLAIM;
        } else {
            send(player, "autoclaim.usage");
            return;
        }
        FactionPlayer member = member(player);
        if (member == null || member.getFaction() == null) {
            send(player, "no-clan");
            return;
        }
        String permission = mode == Mode.CLAIM ? "claim" : "unclaim";
        if (!plugin.getRolesService().can(member, permission)) {
            send(player, "autoclaim.no-permission", "%permission%", permission);
            return;
        }
        UUID id = player.getUniqueId();
        Set<Mode> modes = toggles.computeIfAbsent(id, ignored -> EnumSet.noneOf(Mode.class));
        boolean enabled;
        synchronized (modes) {
            if (modes.contains(mode)) {
                modes.remove(mode);
                enabled = false;
            } else {
                modes.add(mode);
                enabled = true;
            }
        }
        query(player, () -> {
            plugin.getDatabaseProvider().getMarkerPreferenceDAO().setPreference(id,
                    mode == Mode.CLAIM ? AUTO_CLAIM : AUTO_UNCLAIM, enabled);
            return enabled;
        }, value -> send(player, value ? "autoclaim.enabled" : "autoclaim.disabled",
                "%mode%", mode == Mode.CLAIM ? "autoclaim" : "autounclaim"));
    }

    @Override
    public List<String> complete(Player player, String[] args) {
        if (args.length == 1) {
            return java.util.Arrays.asList("autoclaim", "autounclaim");
        }
        return Collections.emptyList();
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        plugin.getDatabaseExecutor().run(() -> {
            Set<Mode> modes = EnumSet.noneOf(Mode.class);
            if (Boolean.TRUE.equals(plugin.getDatabaseProvider().getMarkerPreferenceDAO()
                    .getPreference(id, AUTO_CLAIM))) {
                modes.add(Mode.CLAIM);
            }
            if (Boolean.TRUE.equals(plugin.getDatabaseProvider().getMarkerPreferenceDAO()
                    .getPreference(id, AUTO_UNCLAIM))) {
                modes.add(Mode.UNCLAIM);
            }
            if (modes.isEmpty()) {
                toggles.remove(id);
            } else {
                toggles.put(id, modes);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        toggles.remove(event.getPlayer().getUniqueId());
        cooldowns.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(ignoreCancelled = true, priority = EventPriority.MONITOR)
    public void onMove(PlayerMoveEvent event) {
        if (event.getTo() == null || event.getFrom().getWorld() != event.getTo().getWorld()) {
            return;
        }
        if ((event.getFrom().getBlockX() >> 4) == (event.getTo().getBlockX() >> 4)
                && (event.getFrom().getBlockZ() >> 4) == (event.getTo().getBlockZ() >> 4)) {
            return;
        }
        Player player = event.getPlayer();
        Set<Mode> modes = toggles.get(player.getUniqueId());
        if (modes == null || modes.isEmpty() || !player.hasPermission("mineclans.autoclaim")) {
            return;
        }
        long cooldown = cooldownMillis();
        long now = System.currentTimeMillis();
        Long last = cooldowns.get(player.getUniqueId());
        if (last != null && now - last < cooldown) {
            return;
        }
        FactionPlayer member = member(player);
        if (member == null || member.getFaction() == null) {
            return;
        }
        Faction faction = member.getFaction();
        Location location = event.getTo();
        int chunkX = location.getBlockX() >> 4;
        int chunkZ = location.getBlockZ() >> 4;
        String world = location.getWorld().getName();
        ChunkCoordinate claim = plugin.getClaimedChunks().getChunkAt(chunkX, chunkZ, world);
        if (modes.contains(Mode.CLAIM) && claim == null
                && plugin.getRolesService().can(member, "claim")) {
            if (!Boolean.TRUE.equals(plugin.getConfigService().get("autoclaim", "require-adjacent"))
                    || adjacent(faction, chunkX, chunkZ, world)) {
                cooldowns.put(player.getUniqueId(), now);
                UUID factionId = faction.getId();
                MineClans.runDatabaseThenForEntity(player,
                        () -> plugin.getAPI().claimChunk(factionId, chunkX, chunkZ, world, true),
                        result -> announce(player, result, chunkX, chunkZ));
            }
        } else if (modes.contains(Mode.UNCLAIM) && claim != null
                && faction.getId().equals(claim.getFactionId())
                && plugin.getRolesService().can(member, "unclaim")) {
            cooldowns.put(player.getUniqueId(), now);
            UUID factionId = faction.getId();
            MineClans.runDatabaseThenForEntity(player,
                    () -> plugin.getAPI().getClaimedChunks().unclaimOwnedChunk(factionId, chunkX, chunkZ, world),
                    removed -> send(player, removed ? "autoclaim.unclaimed" : "autoclaim.failed",
                            "%x%", String.valueOf(chunkX), "%z%", String.valueOf(chunkZ)));
        }
    }

    private void announce(Player player, ClaimResult result, int chunkX, int chunkZ) {
        send(player, result.isSuccess() ? "autoclaim.claimed" : "autoclaim.failed",
                "%x%", String.valueOf(chunkX), "%z%", String.valueOf(chunkZ));
    }

    private boolean adjacent(Faction faction, int x, int z, String world) {
        for (int[] offset : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            ChunkCoordinate claim = plugin.getClaimedChunks().getChunkAt(
                    x + offset[0], z + offset[1], world);
            if (claim != null && faction.getId().equals(claim.getFactionId())) {
                return true;
            }
        }
        return false;
    }

    private long cooldownMillis() {
        Object value = plugin.getConfigService().get("autoclaim", "cooldown-seconds");
        long seconds = value instanceof Number ? ((Number) value).longValue() : 2L;
        return Math.max(0L, seconds) * 1000L;
    }
}
