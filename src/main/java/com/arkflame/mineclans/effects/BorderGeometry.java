package com.arkflame.mineclans.effects;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure geometry and throttling helpers for the client-side claim borders.
 * Deliberately free of Bukkit types so it can be computed off-thread.
 */
public final class BorderGeometry {
    public enum Side {
        NORTH, EAST, SOUTH, WEST
    }

    public static final class Point {
        public final double x;
        public final double z;

        public Point(double x, double z) {
            this.x = x;
            this.z = z;
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) {
                return true;
            }
            if (!(other instanceof Point)) {
                return false;
            }
            Point point = (Point) other;
            return Double.compare(x, point.x) == 0 && Double.compare(z, point.z) == 0;
        }

        @Override
        public int hashCode() {
            return 31 * Double.hashCode(x) + Double.hashCode(z);
        }

        @Override
        public String toString() {
            return "Point{" + x + ", " + z + '}';
        }
    }

    private static final double MIN_SPACING = 1.0;
    private static final double MAX_SPACING = 16.0;

    private BorderGeometry() {
    }

    /** Clamps a configured spacing to a value the chunk grid can represent. */
    public static double clampSpacing(double spacing) {
        if (Double.isNaN(spacing) || Double.isInfinite(spacing)) {
            return 4.0;
        }
        return Math.max(MIN_SPACING, Math.min(MAX_SPACING, spacing));
    }

    /** Number of segments used along one 16-block chunk edge. */
    public static int steps(double spacing) {
        double clamped = clampSpacing(spacing);
        return Math.max(1, (int) Math.floor(16.0 / clamped));
    }

    /**
     * Points along one side of a chunk. Both ends are included, so a corner is
     * generated for each side that touches it.
     */
    public static List<Point> side(int chunkX, int chunkZ, Side side, double spacing) {
        int steps = steps(spacing);
        double step = 16.0 / steps;
        double minX = chunkX << 4;
        double minZ = chunkZ << 4;
        double maxX = minX + 16.0;
        double maxZ = minZ + 16.0;
        List<Point> points = new ArrayList<>(steps + 1);
        for (int i = 0; i <= steps; i++) {
            double offset = i * step;
            switch (side) {
                case NORTH:
                    points.add(new Point(minX + offset, minZ));
                    break;
                case EAST:
                    points.add(new Point(maxX, minZ + offset));
                    break;
                case SOUTH:
                    points.add(new Point(maxX - offset, maxZ));
                    break;
                case WEST:
                    points.add(new Point(minX, maxZ - offset));
                    break;
                default:
                    break;
            }
        }
        return points;
    }

    /** Points around the whole chunk, each corner generated exactly once. */
    public static List<Point> perimeter(int chunkX, int chunkZ, double spacing) {
        int steps = steps(spacing);
        List<Point> points = new ArrayList<>(4 * steps);
        for (Side side : Side.values()) {
            List<Point> sidePoints = side(chunkX, chunkZ, side, spacing);
            points.addAll(sidePoints.subList(0, steps));
        }
        return points;
    }

    /**
     * Points only along the sides that are exposed, i.e. not shared with a
     * chunk owned by the same faction. Each corner is still generated once.
     */
    public static List<Point> border(int chunkX, int chunkZ, double spacing, boolean north, boolean east,
            boolean south, boolean west) {
        int steps = steps(spacing);
        List<Point> points = new ArrayList<>(4 * steps);
        if (north) {
            addSide(points, side(chunkX, chunkZ, Side.NORTH, spacing), steps);
        }
        if (east) {
            addSide(points, side(chunkX, chunkZ, Side.EAST, spacing), steps);
        }
        if (south) {
            addSide(points, side(chunkX, chunkZ, Side.SOUTH, spacing), steps);
        }
        if (west) {
            addSide(points, side(chunkX, chunkZ, Side.WEST, spacing), steps);
        }
        return points;
    }

    private static void addSide(List<Point> points, List<Point> side, int steps) {
        points.addAll(side.subList(0, Math.min(steps, side.size())));
    }

    public static String chunkKey(String world, int chunkX, int chunkZ) {
        return world + ':' + chunkX + ':' + chunkZ;
    }

    public static boolean needsRefresh(String previousKey, String currentKey) {
        return currentKey != null && !currentKey.equals(previousKey);
    }

    /**
     * Throttle for redraws of the same chunk. A redraw is allowed when the
     * chunk changed or when the minimum interval has elapsed.
     */
    public static boolean needsRefresh(String previousKey, String currentKey, long lastDrawAt, long now,
            long minIntervalMillis) {
        if (!needsRefresh(previousKey, currentKey)) {
            return false;
        }
        return minIntervalMillis <= 0 || now - lastDrawAt >= minIntervalMillis;
    }

    /** True while a permanent toggle or a temporary claim/enter window is active. */
    public static boolean active(boolean enabled, long expiresAt, long now) {
        return enabled || expiresAt > now;
    }

    public static boolean withinRadius(int originX, int originZ, int chunkX, int chunkZ, int radius) {
        int safeRadius = Math.max(0, radius);
        return Math.abs(chunkX - originX) <= safeRadius && Math.abs(chunkZ - originZ) <= safeRadius;
    }
}
