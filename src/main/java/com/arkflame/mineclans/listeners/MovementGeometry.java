package com.arkflame.mineclans.listeners;

/**
 * Allocation-free geometry checks used by the per-move listener. Every method is a
 * handful of integer or double comparisons so it can run on each PlayerMoveEvent.
 */
public final class MovementGeometry {

    /** Teleport cancellation radius: squared distance beyond which the teleport is cancelled. */
    public static final double TELEPORT_CANCEL_DISTANCE_SQUARED = 1.0;

    private MovementGeometry() {
    }

    /** Chunk coordinate of a block coordinate (16 blocks per chunk). */
    public static int chunkOf(int blockCoordinate) {
        return blockCoordinate >> 4;
    }

    /**
     * True when the move crosses a chunk border or changes world. A move inside the
     * same chunk of the same world is the common case and must exit here.
     */
    public static boolean changedChunk(boolean sameWorld, int fromBlockX, int fromBlockZ, int toBlockX, int toBlockZ) {
        return !sameWorld || chunkOf(fromBlockX) != chunkOf(toBlockX) || chunkOf(fromBlockZ) != chunkOf(toBlockZ);
    }

    /** True when only the head rotated: same world and identical exact position. */
    public static boolean isRotationOnly(boolean sameWorld, double fromX, double fromY, double fromZ,
            double toX, double toY, double toZ) {
        return sameWorld && fromX == toX && fromY == toY && fromZ == toZ;
    }

    /**
     * True when a teleporting player has moved far enough from the start to cancel.
     * Callers only compute {@code distanceSquared} when the worlds match, because
     * Bukkit rejects cross-world distance calls.
     */
    public static boolean isBeyondCancelRadius(boolean sameWorld, double distanceSquared) {
        return !sameWorld || distanceSquared > TELEPORT_CANCEL_DISTANCE_SQUARED;
    }
}
