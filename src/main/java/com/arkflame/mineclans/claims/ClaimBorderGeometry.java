package com.arkflame.mineclans.claims;

/**
 * Pure geometry for claim border particles. It has no Bukkit types, so the rules can be
 * unit tested on the host.
 *
 * <p>
 * The caller supplies chunk ownership through {@link Ownership} (null means unclaimed) and
 * the viewer's owner key. {@link #collect} walks the chunks around the viewer, nearest ring
 * first, and writes border sample points into a reusable {@link Points} buffer. Its capacity
 * is the sample cap, so a viewer never gets more samples than the buffer holds.
 *
 * <p>
 * Edge rules for a claimed chunk and one of its four edges:
 * <ul>
 * <li>Neighbour of the same owner: the edge is interior and is not drawn.</li>
 * <li>Neighbour unclaimed, or outside the viewer's radius: the edge is drawn.</li>
 * <li>Neighbour of a different owner inside the radius: the edge is drawn once, by the
 * chunk that comes first in (chunkX, chunkZ) order.</li>
 * </ul>
 * Each drawn edge emits {@code pointsPerEdge} samples on the half-open range [start, end),
 * so a closed loop of drawn edges has one sample per corner and no duplicate corners.
 */
public final class ClaimBorderGeometry {
    public static final int CHUNK_SIZE = 16;
    public static final int MAX_POINTS_PER_EDGE = CHUNK_SIZE;
    public static final int MAX_VIEW_RADIUS = 4;

    private static final int NORTH = 0;
    private static final int EAST = 1;
    private static final int SOUTH = 2;
    private static final int WEST = 3;
    private static final int[] DX = { 0, 1, 0, -1 };
    private static final int[] DZ = { -1, 0, 1, 0 };

    private ClaimBorderGeometry() {
    }

    /** Chunk ownership source. Returns the owner key, or null when the chunk is unclaimed. */
    public interface Ownership {
        Object ownerOf(int chunkX, int chunkZ);
    }

    /** Reusable buffer of border samples. Capacity is fixed at construction. */
    public static final class Points {
        private final double[] xs;
        private final double[] zs;
        private final boolean[] own;
        private int size;

        public Points(int capacity) {
            int cap = Math.max(0, capacity);
            this.xs = new double[cap];
            this.zs = new double[cap];
            this.own = new boolean[cap];
        }

        public int capacity() {
            return xs.length;
        }

        public int size() {
            return size;
        }

        public void clear() {
            size = 0;
        }

        public double x(int index) {
            return xs[index];
        }

        public double z(int index) {
            return zs[index];
        }

        /** True when the sample belongs to a chunk the viewer owns (drawn in the own style). */
        public boolean isOwn(int index) {
            return own[index];
        }

        /** Adds a sample. Returns false, and adds nothing, when the buffer is full. */
        boolean add(double x, double z, boolean isOwn) {
            if (size >= xs.length) {
                return false;
            }
            xs[size] = x;
            zs[size] = z;
            own[size] = isOwn;
            size++;
            return true;
        }
    }

    /** Immutable, clamped border settings read from the claims configuration. */
    public static final class Settings {
        public static final double MIN_DENSITY = 1.0 / CHUNK_SIZE;
        public static final double MAX_DENSITY = 1.0;

        public final boolean enabled;
        public final double density;
        public final int viewRadius;
        public final int maxSpawns;
        public final long refreshTicks;

        public Settings(boolean enabled, double density, int viewRadius, int maxSpawns, long refreshTicks) {
            this.enabled = enabled;
            this.density = clampDouble(density, MIN_DENSITY, MAX_DENSITY);
            this.viewRadius = clampInt(viewRadius, 0, MAX_VIEW_RADIUS);
            this.maxSpawns = Math.max(0, maxSpawns);
            this.refreshTicks = Math.max(1L, refreshTicks);
        }

        /** Samples per edge: density is particles per block, so 0.5 gives 8 per 16-block edge. */
        public int pointsPerEdge() {
            return clampInt((int) Math.round(CHUNK_SIZE * density), 1, MAX_POINTS_PER_EDGE);
        }

        /** Samples allowed per refresh, given how many Y layers each sample is spawned on. */
        public int maxSamples(int yLayers) {
            return yLayers <= 0 ? 0 : maxSpawns / yLayers;
        }
    }

    /**
     * Collects the border samples visible to a viewer standing in the given chunk.
     *
     * @param owners          chunk ownership source
     * @param viewerOwner     the viewer's owner key, or null when the viewer has no faction
     * @param centerChunkX    chunk X of the viewer
     * @param centerChunkZ    chunk Z of the viewer
     * @param viewRadius      chunks around the viewer to consider (clamped to 0..4)
     * @param pointsPerEdge   samples per drawn edge (clamped to 1..16)
     * @param out             reusable buffer; cleared first, and its capacity is the cap
     * @return the number of samples written to {@code out}
     */
    public static int collect(Ownership owners, Object viewerOwner, int centerChunkX, int centerChunkZ,
            int viewRadius, int pointsPerEdge, Points out) {
        out.clear();
        int radius = clampInt(viewRadius, 0, MAX_VIEW_RADIUS);
        int samples = clampInt(pointsPerEdge, 1, MAX_POINTS_PER_EDGE);
        double step = CHUNK_SIZE / (double) samples;

        for (int ring = 0; ring <= radius; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) {
                        continue;
                    }
                    int chunkX = centerChunkX + dx;
                    int chunkZ = centerChunkZ + dz;
                    Object owner = owners.ownerOf(chunkX, chunkZ);
                    if (owner == null) {
                        continue;
                    }
                    boolean own = owner.equals(viewerOwner);
                    for (int dir = 0; dir < 4; dir++) {
                        int nX = chunkX + DX[dir];
                        int nZ = chunkZ + DZ[dir];
                        Object neighbour = owners.ownerOf(nX, nZ);
                        if (neighbour != null) {
                            if (neighbour.equals(owner)) {
                                continue; // interior edge between own claims
                            }
                            boolean neighbourInView = Math.max(Math.abs(nX - centerChunkX),
                                    Math.abs(nZ - centerChunkZ)) <= radius;
                            if (neighbourInView && !precedes(chunkX, chunkZ, nX, nZ)) {
                                continue; // the neighbour's side draws this shared edge
                            }
                        }
                        if (!emitEdge(out, dir, chunkX, chunkZ, samples, step, own)) {
                            return out.size();
                        }
                    }
                }
            }
        }
        return out.size();
    }

    private static boolean emitEdge(Points out, int dir, int chunkX, int chunkZ, int samples, double step,
            boolean own) {
        double minX = chunkX * (double) CHUNK_SIZE;
        double minZ = chunkZ * (double) CHUNK_SIZE;
        double maxX = minX + CHUNK_SIZE;
        double maxZ = minZ + CHUNK_SIZE;
        for (int i = 0; i < samples; i++) {
            double t = step * i;
            boolean added;
            switch (dir) {
                case NORTH:
                    added = out.add(minX + t, minZ, own);
                    break;
                case EAST:
                    added = out.add(maxX, minZ + t, own);
                    break;
                case SOUTH:
                    added = out.add(maxX - t, maxZ, own);
                    break;
                default:
                    added = out.add(minX, maxZ - t, own);
                    break;
            }
            if (!added) {
                return false;
            }
        }
        return true;
    }

    private static boolean precedes(int ax, int az, int bx, int bz) {
        return ax < bx || (ax == bx && az < bz);
    }

    private static int clampInt(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clampDouble(double value, double min, double max) {
        if (Double.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
