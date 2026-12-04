package com.arkflame.mineclans.radar;

import java.util.UUID;

/**
 * Fixed-capacity buffer of the nearest radar targets for one viewer. Preallocated once per viewer and reused every
 * pass: offering a candidate never allocates, and the list stays sorted nearest first (name breaks ties), so no sort
 * runs over the full candidate set. It also remembers the last frame that was sent, so an unchanged frame can skip
 * building the action-bar string.
 *
 * <p>Not thread-safe: each instance is only used by its viewer's region thread.
 */
public final class RadarTopK {
    /** Largest target count the buffer can hold; radar.yml max-targets is clamped to this. */
    public static final int MAX_TARGETS = 20;

    private final double[] distSq = new double[MAX_TARGETS];
    private final double[] dx = new double[MAX_TARGETS];
    private final double[] dz = new double[MAX_TARGETS];
    private final String[] names = new String[MAX_TARGETS];
    private final RadarRules.Relation[] relations = new RadarRules.Relation[MAX_TARGETS];
    private final int[] arrows = new int[MAX_TARGETS];
    private int size;
    private int limit = MAX_TARGETS;

    /** The frame last sent to the viewer; compared against the current frame before any string is built. */
    private final String[] sentNames = new String[MAX_TARGETS];
    private final RadarRules.Relation[] sentRelations = new RadarRules.Relation[MAX_TARGETS];
    private final int[] sentMeters = new int[MAX_TARGETS];
    private final int[] sentArrows = new int[MAX_TARGETS];
    private int sentSize = -1;

    /** Sets how many nearest targets are kept; values are clamped to 1..{@link #MAX_TARGETS}. */
    public void setLimit(int target) {
        limit = Math.max(1, Math.min(MAX_TARGETS, target));
    }

    public void clear() {
        size = 0;
    }

    public int size() {
        return size;
    }

    /**
     * Offers one candidate. It is kept only when it is nearer than the current worst kept entry (or there is room).
     * Squared distance is compared, so no square root runs per candidate.
     */
    public void offer(String name, RadarRules.Relation relation, double ox, double oy, double oz) {
        double dSq = ox * ox + oy * oy + oz * oz;
        int cap = limit;
        if (size == cap && !before(dSq, name, cap - 1)) {
            return;
        }
        int i;
        if (size < cap) {
            i = size;
            size++;
        } else {
            i = cap - 1;
        }
        while (i > 0 && before(dSq, name, i - 1)) {
            distSq[i] = distSq[i - 1];
            dx[i] = dx[i - 1];
            dz[i] = dz[i - 1];
            names[i] = names[i - 1];
            relations[i] = relations[i - 1];
            i--;
        }
        distSq[i] = dSq;
        dx[i] = ox;
        dz[i] = oz;
        names[i] = name;
        relations[i] = relation;
    }

    /** True when a candidate with this distance and name sorts ahead of the entry at {@code j}. */
    private boolean before(double dSq, String name, int j) {
        if (dSq != distSq[j]) {
            return dSq < distSq[j];
        }
        return name.compareTo(names[j]) < 0;
    }

    public String nameAt(int i) {
        return names[i];
    }

    public RadarRules.Relation relationAt(int i) {
        return relations[i];
    }

    /** Whole blocks to the target, rounded down; valid for the current frame. */
    public int metersAt(int i) {
        return (int) Math.sqrt(distSq[i]);
    }

    /** Arrow index (see {@link RadarRules#ARROW_COUNT}) for the current frame, computed by {@link #prepare}. */
    public int arrowAt(int i) {
        return arrows[i];
    }

    /**
     * Computes the arrows for this frame relative to the viewer's yaw and reports whether the frame differs from the
     * last one sent. Call before building the action-bar line; a false return means the line can be skipped.
     */
    public boolean prepare(float viewerYaw) {
        for (int i = 0; i < size; i++) {
            arrows[i] = RadarRules.arrowIndex(viewerYaw, dx[i], dz[i]);
        }
        if (sentSize != size) {
            return true;
        }
        for (int i = 0; i < size; i++) {
            if (arrows[i] != sentArrows[i] || metersAt(i) != sentMeters[i] || relations[i] != sentRelations[i]
                    || !names[i].equals(sentNames[i])) {
                return true;
            }
        }
        return false;
    }

    /** Records the frame that was just sent, so the next {@link #prepare} can compare against it. */
    public void markSent() {
        for (int i = 0; i < size; i++) {
            sentNames[i] = names[i];
            sentRelations[i] = relations[i];
            sentMeters[i] = metersAt(i);
            sentArrows[i] = arrows[i];
        }
        sentSize = size;
    }

    /** Forgets the sent frame, so the next non-empty frame is always sent. */
    public void forgetSent() {
        sentSize = -1;
    }

    /** Answers whether a clan is allied with the viewer's clan. Built once per viewer per pass, not per candidate. */
    public interface AllyLookup {
        boolean isAllied(UUID clanId);
    }

    /**
     * Pure per-candidate step of the radar scan: keeps a snapshot when it is in the viewer's horizontal-and-vertical
     * radius and in the same world, and its relation is visible. Shared by the live renderer and the micro-benchmark,
     * so the benchmark measures the code that runs in production.
     */
    public static void consider(RadarTopK top, RadarSnapshot other, UUID viewerId, UUID worldId, double fx, double fy,
            double fz, double radiusSq, UUID myClan, AllyLookup allies, boolean includeEnemies, boolean bloodbath) {
        // Radius first: most candidates are out of range, and the UUID comparisons below are then skipped for them.
        double ox = other.getX() - fx;
        double oy = other.getY() - fy;
        double oz = other.getZ() - fz;
        if (ox * ox + oy * oy + oz * oz > radiusSq) {
            return;
        }
        if (!worldId.equals(other.getWorldId()) || other.getPlayerId().equals(viewerId)) {
            return;
        }
        boolean allied = other.getClanId() != null && allies.isAllied(other.getClanId());
        RadarRules.Relation relation = RadarRules.classify(myClan, other.getClanId(), allied, includeEnemies);
        if (relation == RadarRules.Relation.IGNORE && bloodbath) {
            relation = RadarRules.Relation.ENEMY;
        }
        if (relation == RadarRules.Relation.IGNORE) {
            return;
        }
        top.offer(other.getName(), relation, ox, oy, oz);
    }
}
