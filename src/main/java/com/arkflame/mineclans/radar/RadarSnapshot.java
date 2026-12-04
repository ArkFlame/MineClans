package com.arkflame.mineclans.radar;

import java.util.UUID;

/**
 * Immutable position of one player, written by that player's own region thread and read by other threads. Nothing
 * reads another player's live Bukkit state across regions: viewers and Bloodbath death checks use these snapshots.
 * No Bukkit types, so the rules stay testable without a server.
 */
public final class RadarSnapshot {
    private final UUID playerId;
    private final String name;
    private final UUID worldId;
    private final double x;
    private final double y;
    private final double z;
    /** Clan id, or null when the player has no clan. */
    private final UUID clanId;
    /** Radar pass number at which this exact state was recorded (it is not rewritten while the state is unchanged). */
    private final long tick;

    public RadarSnapshot(UUID playerId, String name, UUID worldId, double x, double y, double z, UUID clanId,
            long tick) {
        this.playerId = playerId;
        this.name = name;
        this.worldId = worldId;
        this.x = x;
        this.y = y;
        this.z = z;
        this.clanId = clanId;
        this.tick = tick;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public String getName() {
        return name;
    }

    public UUID getWorldId() {
        return worldId;
    }

    public double getX() {
        return x;
    }

    public double getY() {
        return y;
    }

    public double getZ() {
        return z;
    }

    public UUID getClanId() {
        return clanId;
    }

    public long getTick() {
        return tick;
    }

    /** True when this snapshot already holds exactly this state, so the caller can keep it instead of allocating. */
    public boolean sameState(String name, UUID worldId, double x, double y, double z, UUID clanId) {
        return this.x == x && this.y == y && this.z == z && this.worldId.equals(worldId)
                && equalsNullable(this.clanId, clanId) && this.name.equals(name);
    }

    private static boolean equalsNullable(Object a, Object b) {
        return a == null ? b == null : a.equals(b);
    }
}
