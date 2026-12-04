package com.arkflame.mineclans.managers;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.MineClansAPI;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.commands.subcommands.FactionsFlyCommand;
import com.arkflame.mineclans.commands.subcommands.FactionsGodCommand;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.modernlib.utils.Players;

public class FactionBenefitsManager {
    /**
     * A tracked chunk. The world is kept as the outer map key and the packed
     * chunk coordinate as the inner key, so movement handling does not build a
     * string for every nearby chunk lookup.
     */
    private static final class ChunkRef {
        private final String worldName;
        private final long key;

        private ChunkRef(String worldName, long key) {
            this.worldName = worldName;
            this.key = key;
        }
    }

    /** Resolves the live claim index. A supplier, because the plugin builds it after this manager. */
    private final Supplier<ClaimedChunks> claims;
    /** Resolves the faction profile of an online player. */
    private final Function<Player, FactionPlayer> profiles;

    private final Map<String, Map<Long, Set<UUID>>> playersInChunks = new ConcurrentHashMap<>();
    private final Map<UUID, ChunkRef> playerChunks = new ConcurrentHashMap<>();

    public FactionBenefitsManager() {
        this(MineClans.getInstance().getAPI());
    }

    public FactionBenefitsManager(MineClansAPI api) {
        this(api::getClaimedChunks, player -> api.getFactionPlayer(player));
    }

    /** Testable seam: the claim index and profile lookup are injected instead of read from the plugin singleton. */
    public FactionBenefitsManager(Supplier<ClaimedChunks> claims, Function<Player, FactionPlayer> profiles) {
        this.claims = claims;
        this.profiles = profiles;
    }

    /**
     * Packed chunk key. Chunk coordinates fit in 26 bits each in practice, so a
     * single long is enough for an in-memory index.
     */
    private static long chunkKey(int chunkX, int chunkZ) {
        return ((long) chunkX << 32) | (chunkZ & 0xFFFFFFFFL);
    }

    public String getChunkKey(String worldName, int chunkX, int chunkZ) {
        return worldName + ":" + chunkX + ":" + chunkZ;
    }

    public Collection<UUID> getPlayersInChunk(String worldName, int chunkX, int chunkZ) {
        Map<Long, Set<UUID>> world = playersInChunks.get(worldName);
        if (world == null) {
            return Collections.emptyList();
        }
        Set<UUID> players = world.get(chunkKey(chunkX, chunkZ));
        return players == null ? Collections.emptyList() : players;
    }

    public Collection<UUID> getNearbyPlayers(String worldName, int chunkX, int chunkZ, int radius) {
        Map<Long, Set<UUID>> world = playersInChunks.get(worldName);
        if (world == null || world.isEmpty()) {
            return Collections.emptyList();
        }
        Set<UUID> nearbyPlayers = null;
        for (int x = -radius; x <= radius; x++) {
            for (int z = -radius; z <= radius; z++) {
                Set<UUID> players = world.get(chunkKey(chunkX + x, chunkZ + z));
                if (players == null || players.isEmpty()) {
                    continue;
                }
                if (nearbyPlayers == null) {
                    // Allocated lazily: most lookups find no neighbours at all.
                    nearbyPlayers = ConcurrentHashMap.newKeySet();
                }
                nearbyPlayers.addAll(players);
            }
        }
        return nearbyPlayers == null ? Collections.emptyList() : nearbyPlayers;
    }

    public Collection<UUID> getNearbyPlayers(Player player, int radius) {
        Location location = player.getLocation();
        return getNearbyPlayers(location.getWorld().getName(), location.getBlockX() >> 4, location.getBlockZ() >> 4,
                radius);
    }

    /**
     * Moves a player's index entry. Mutations hold the manager lock: a prune of an emptied chunk must not race an
     * add to the same chunk, or the add lands in a set that is already unlinked and the player vanishes from the index.
     */
    public synchronized void setChunk(String worldName, int chunkX, int chunkZ, UUID playerId) {
        removeFromCurrentChunk(playerId);
        long key = chunkKey(chunkX, chunkZ);
        playersInChunks.computeIfAbsent(worldName, k -> new ConcurrentHashMap<>())
                .computeIfAbsent(key, k -> ConcurrentHashMap.newKeySet()).add(playerId);
        playerChunks.put(playerId, new ChunkRef(worldName, key));
    }

    public void setChunk(Player player, Location to) {
        // A null location, or one without a world (not yet loaded), means the player is no longer in any tracked chunk.
        if (to == null || to.getWorld() == null) {
            removeFromCurrentChunk(player.getUniqueId());
            return;
        }
        int chunkX = to.getBlockX() >> 4;
        int chunkZ = to.getBlockZ() >> 4;
        String worldName = to.getWorld().getName();
        setChunk(worldName, chunkX, chunkZ, player.getUniqueId());
    }

    /**
     * Removes a player from their chunk index and prunes empty world/chunk maps so
     * the index cannot grow without bound on long-running servers.
     */
    private synchronized void removeFromCurrentChunk(UUID playerId) {
        ChunkRef previous = playerChunks.remove(playerId);
        if (previous == null) {
            return;
        }
        Map<Long, Set<UUID>> world = playersInChunks.get(previous.worldName);
        if (world == null) {
            return;
        }
        Set<UUID> players = world.get(previous.key);
        if (players != null) {
            players.remove(playerId);
            if (players.isEmpty()) {
                world.remove(previous.key, players);
                if (world.isEmpty()) {
                    playersInChunks.remove(previous.worldName, world);
                }
            }
        }
    }

    /**
     * Drops every tracked player so the plugin does not retain references after
     * a reload or disable.
     */
    public synchronized void clear() {
        playersInChunks.clear();
        playerChunks.clear();
    }

    private boolean isChunkClaimedBySameFaction(int chunkX, int chunkZ, String worldName, UUID factionId) {
        ChunkCoordinate claim = claims.get().getChunkAt(chunkX, chunkZ, worldName);
        return claim != null && factionId.equals(claim.getFactionId());
    }

    public boolean canUseRankBenefits(FactionPlayer factionPlayer, Player player) {
        Location location = player.getLocation();
        Faction faction = factionPlayer == null ? null : factionPlayer.getFaction();
        return canUseRankBenefits(faction, player.getUniqueId(), location.getWorld().getName(),
                location.getBlockX() >> 4, location.getBlockZ() >> 4);
    }

    /**
     * Rank benefits (fly, god mode) apply only inside the member's own clan claim, and only when no
     * non-member is standing in the same or an adjacent chunk.
     */
    boolean canUseRankBenefits(Faction faction, UUID playerId, String worldName, int chunkX, int chunkZ) {
        // Player must be in a faction
        if (faction == null) {
            return false;
        }

        // Check if current chunk is claimed by same faction
        if (!isChunkClaimedBySameFaction(chunkX, chunkZ, worldName, faction.getId())) {
            return false;
        }

        Collection<UUID> playersInChunk = getNearbyPlayers(worldName, chunkX, chunkZ, 1);
        if (playersInChunk.isEmpty()) {
            return true;
        }
        for (UUID playerInChunkId : playersInChunk) {
            if (playerInChunkId != null && !playerInChunkId.equals(playerId)) {
                if (!faction.isMember(playerInChunkId)) {
                    return false;
                }
            }
        }

        return true;
    }

    public void updateBenefits(Player player) {
        FactionPlayer factionPlayer = profiles.apply(player);
        if (factionPlayer == null) {
            return;
        }
        if (MineClans.getInstance().getPerkService() != null) {
            MineClans.getInstance().getPerkService().apply(factionPlayer, player);
        }
        if (factionPlayer.isGodMode() || factionPlayer.isFlying()) {
            ConfigWrapper messages = MineClans.getInstance().getMessages(player);
            boolean canUseRankBenefits = canUseRankBenefits(factionPlayer, player);
            if (factionPlayer.isGodMode()) {
                boolean invulnerable = !canUseRankBenefits;
                if (factionPlayer.canReceiveDamage() != invulnerable) {
                    factionPlayer.setCanReceiveDamage(invulnerable);
                    if (invulnerable) {
                        ChatColors.sendMessage(player,
                                ChatColors.color(messages.getText(FactionsGodCommand.BASE_PATH + "activated")));
                    } else {
                        ChatColors.sendMessage(player,
                                ChatColors.color(messages.getText(FactionsGodCommand.BASE_PATH + "deactivated")));
                    }
                }
            }
            if (factionPlayer.isFlying()) {
                boolean canFly = canUseRankBenefits;
                if (player.getAllowFlight() != canFly) {
                    Players.setFlying(player, canFly);
                    if (canFly) {
                        ChatColors.sendMessage(player,
                                ChatColors.color(messages.getText(FactionsFlyCommand.BASE_PATH + "activated")));
                    } else {
                        ChatColors.sendMessage(player,
                                ChatColors.color(messages.getText(FactionsFlyCommand.BASE_PATH + "deactivated")));
                    }
                }
            }
        }
    }

    public void updateBenefits(UUID uuid) {
        Player player = Bukkit.getPlayer(uuid);
        if (player != null && player.isOnline()) {
            updateBenefits(player);
        }
    }
}
