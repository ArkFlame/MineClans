package com.arkflame.mineclans.tasks;

import java.util.Collection;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.MineClansAPI;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.utils.particle.ParticleUtil;

public class ClaimedChunksParticleTask {
    private static String[] SAME_FACTION_PARTICLE = { "VILLAGER_HAPPY", "HAPPY_VILLAGER" };
    private static String[] ENEMY_FACTION_PARTICLE = { "FLAME" };
    private final MineClansAPI api;

    public ClaimedChunksParticleTask() {
        this.api = MineClans.getInstance().getAPI();
    }

    public void tick() {
        // Iterate the live collection; players without a cached map-view flag are
        // skipped before any region task is scheduled.
        Collection<? extends Player> online = Bukkit.getOnlinePlayers();
        if (online.isEmpty()) {
            return;
        }
        for (Player player : online) {
            if (player == null || !player.isOnline()) {
                continue;
            }
            // Only schedule a region task for players that actually want the
            // overlay; everyone else would just add empty work every interval.
            FactionPlayer factionPlayer = MineClans.getInstance().getFactionPlayerManager()
                    .getIfCached(player.getUniqueId());
            if (factionPlayer == null || !factionPlayer.isMapViewer()) {
                continue;
            }
            MineClans.runForEntity(player, () -> drawForPlayer(player));
        }
    }

    private void drawForPlayer(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        FactionPlayer factionPlayer = MineClans.getInstance().getFactionPlayerManager()
                .getIfCached(player.getUniqueId());
        if (factionPlayer == null || !factionPlayer.isMapViewer()) {
            return;
        }
        Location playerLoc = player.getLocation();
        int centerX = playerLoc.getBlockX() >> 4;
        int centerZ = playerLoc.getBlockZ() >> 4;
        double y = playerLoc.getY() + 1; // Player's Y position +1
        String worldName = playerLoc.getWorld().getName();
        // Cache-only lookup: the particle task must never block on a faction load.
        Faction faction = factionPlayer.getFactionIfCached();
        ClaimedChunks claims = api.getClaimedChunks();
        UUID factionId = faction == null ? null : faction.getId();

        // Check all 9 chunks in 3x3 grid around player
        for (int xOffset = -1; xOffset <= 1; xOffset++) {
            for (int zOffset = -1; zOffset <= 1; zOffset++) {
                int chunkX = centerX + xOffset;
                int chunkZ = centerZ + zOffset;

                // Check if chunk is claimed
                ChunkCoordinate claim = claims.getChunkAt(chunkX, chunkZ, worldName);
                if (claim != null) {
                    boolean isSameFaction = factionId != null && factionId.equals(claim.getFactionId());
                    String[] factionParticle = isSameFaction ? SAME_FACTION_PARTICLE
                            : ENEMY_FACTION_PARTICLE;

                    // Show particles around chunk borders
                    for (int i = -1; i <= 1; i++) {
                        showChunkBorders(player, chunkX, chunkZ, y + i, factionParticle);
                    }
                }
            }
        }
    }

    private void showChunkBorders(Player player, int chunkX, int chunkZ, double y, String[] particleType) {
        if (particleType == null || particleType.length == 0) {
            return;
        }

        // A single mutable Location is reused for every particle of this chunk
        // border instead of allocating ~36 objects per call.
        Location loc = new Location(player.getWorld(), chunkX << 4, (int) y, chunkZ << 4);

        // Calculate chunk corners
        double minX = loc.getX();
        double maxX = minX + 16;
        double minZ = loc.getZ();
        double maxZ = minZ + 16;

        // Generate particles along the borders
        int pointsPerSide = 8; // Particles per side of the chunk
        double step = 16.0 / pointsPerSide;

        for (int i = 0; i <= pointsPerSide; i++) {
            double offset = step * i;
            // North edge (minZ)
            loc.setX(minX + offset);
            loc.setZ(minZ);
            ParticleUtil.spawnParticle(player, loc, 1, particleType);

            // East edge (maxX)
            loc.setX(maxX);
            loc.setZ(minZ + offset);
            ParticleUtil.spawnParticle(player, loc, 1, particleType);

            // South edge (maxZ)
            loc.setX(maxX - offset);
            loc.setZ(maxZ);
            ParticleUtil.spawnParticle(player, loc, 1, particleType);

            // West edge (minX)
            loc.setX(minX);
            loc.setZ(maxZ - offset);
            ParticleUtil.spawnParticle(player, loc, 1, particleType);
        }
    }

    public static com.arkflame.mineclans.scheduler.ScheduledTaskHandle start(long interval) {
        if (MineClans.scheduler() == null) {
            return com.arkflame.mineclans.scheduler.ScheduledTaskHandle.noop();
        }
        ClaimedChunksParticleTask task = new ClaimedChunksParticleTask();
        return MineClans.scheduler().runTaskTimer(task::tick, 0L, interval);
    }
}
