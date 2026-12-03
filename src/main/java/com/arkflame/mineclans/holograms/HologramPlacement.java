package com.arkflame.mineclans.holograms;

/**
 * Pure geometry for a claim hologram: the centre of the chunk the viewer stands in, at the viewer's eye level plus
 * a configured offset. Nothing here touches the world, so it can run on any thread and is unit tested.
 */
public final class HologramPlacement {
    private static final int CHUNK_SIZE = 16;

    private HologramPlacement() {
    }

    /** A point in world coordinates. */
    public static final class Point {
        public final double x;
        public final double y;
        public final double z;

        Point(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    /**
     * @param playerX      viewer X (feet)
     * @param eyeY         viewer eye height, the vertical reference
     * @param playerZ      viewer Z (feet)
     * @param blockX       viewer block X, used to find the chunk
     * @param blockZ       viewer block Z, used to find the chunk
     * @param heightOffset blocks above the eye, clamped to {@code maxVertical} either way
     * @param maxVertical  largest vertical distance from the eye, in blocks
     * @param maxHorizontal largest horizontal distance from the viewer; a farther chunk centre is pulled in along
     *                      the line toward it
     */
    public static Point compute(double playerX, double eyeY, double playerZ, int blockX, int blockZ,
            double heightOffset, double maxVertical, double maxHorizontal) {
        double centerX = Math.floorDiv(blockX, CHUNK_SIZE) * CHUNK_SIZE + CHUNK_SIZE / 2.0;
        double centerZ = Math.floorDiv(blockZ, CHUNK_SIZE) * CHUNK_SIZE + CHUNK_SIZE / 2.0;

        double dx = centerX - playerX;
        double dz = centerZ - playerZ;
        double length = Math.sqrt(dx * dx + dz * dz);
        double reach = Math.max(0.0, maxHorizontal);
        // length > reach >= 0 implies length > 0, so the division is safe.
        double scale = length > reach ? reach / length : 1.0;

        double x = playerX + dx * scale;
        double z = playerZ + dz * scale;

        double limit = Math.max(0.0, maxVertical);
        double y = eyeY + clamp(heightOffset, -limit, limit);
        return new Point(x, y, z);
    }

    static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }
}
