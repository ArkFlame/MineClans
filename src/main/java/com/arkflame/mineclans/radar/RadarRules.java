package com.arkflame.mineclans.radar;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Pure radar rules: target classification, range, nearest-first capping and direction arrows.
 * No Bukkit types: callers pass coordinates and clan ids.
 */
public final class RadarRules {
    /** Arrows clockwise from straight ahead: front, front-right, right, back-right, back, back-left, left, front-left. */
    private static final String[] ARROWS = {"▲", "↗", "►", "↘", "▼", "↙", "◄", "↖"};

    private RadarRules() {
    }

    public enum Relation {
        MEMBER, ALLY, ENEMY, IGNORE
    }

    /** One radar candidate: a player name, relation, squared distance and the horizontal offset from the viewer. */
    public static final class Target {
        public final String name;
        public final Relation relation;
        public final double distanceSq;
        public final double dx;
        public final double dz;

        public Target(String name, Relation relation, double distanceSq) {
            this(name, relation, distanceSq, 0, 0);
        }

        public Target(String name, Relation relation, double distanceSq, double dx, double dz) {
            this.name = name;
            this.relation = relation;
            this.distanceSq = distanceSq;
            this.dx = dx;
            this.dz = dz;
        }
    }

    /**
     * Classifies a target. Null clan means no clan. Same clan is a member, allied clans are allies, everything else is an
     * enemy only when {@code includeEnemies} is set; otherwise it is ignored.
     */
    public static Relation classify(Object viewerClan, Object targetClan, boolean allied, boolean includeEnemies) {
        if (viewerClan == null || targetClan == null) {
            return Relation.IGNORE;
        }
        if (viewerClan.equals(targetClan)) {
            return Relation.MEMBER;
        }
        if (allied) {
            return Relation.ALLY;
        }
        return includeEnemies ? Relation.ENEMY : Relation.IGNORE;
    }

    /** True when the offset lies within {@code radius} blocks, compared on squared distance (no square root). */
    public static boolean inRadius(double dx, double dy, double dz, double radius) {
        if (radius <= 0) {
            return false;
        }
        return dx * dx + dy * dy + dz * dz <= radius * radius;
    }

    /** Drops ignored targets, sorts nearest first (name breaks ties), and keeps at most {@code cap} entries. */
    public static List<Target> nearest(List<Target> candidates, int cap) {
        List<Target> kept = new ArrayList<>(candidates.size());
        for (Target target : candidates) {
            if (target.relation != Relation.IGNORE) {
                kept.add(target);
            }
        }
        Collections.sort(kept, new Comparator<Target>() {
            @Override
            public int compare(Target a, Target b) {
                int byDistance = Double.compare(a.distanceSq, b.distanceSq);
                return byDistance != 0 ? byDistance : a.name.compareTo(b.name);
            }
        });
        if (cap >= 0 && kept.size() > cap) {
            return new ArrayList<>(kept.subList(0, cap));
        }
        return kept;
    }

    /**
     * Arrow pointing from the viewer toward the target, relative to the viewer's yaw (Minecraft convention: yaw 0 faces
     * +z, forward = (-sin(yaw), cos(yaw)), and the viewer's right-hand side is a positive relative bearing).
     */
    /** The arrow glyph for an index from {@link #arrowIndex}. */
    public static String arrow(int index) {
        return ARROWS[index];
    }

    public static String arrowFor(float viewerYawDegrees, double dx, double dz) {
        return ARROWS[arrowIndex(viewerYawDegrees, dx, dz)];
    }

    /** Number of arrow directions; {@link #arrowIndex} returns a value in [0, ARROW_COUNT). */
    public static final int ARROW_COUNT = 8;

    /** Index of the arrow for the offset, without allocating; used by the per-tick radar frame. */
    public static int arrowIndex(float viewerYawDegrees, double dx, double dz) {
        // The bearing whose forward vector matches (dx, dz) is atan2(-dx, dz).
        double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
        double relative = wrapDegrees(targetYaw - viewerYawDegrees);
        // Sectors are 45 degrees wide and centred on each arrow; they run clockwise on screen from straight ahead.
        int sector = (int) Math.floor((relative + 22.5) / 45.0);
        return Math.floorMod(sector, ARROW_COUNT);
    }

    /** Wraps an angle to the range [-180, 180). */
    static double wrapDegrees(double degrees) {
        double wrapped = (degrees + 180.0) % 360.0;
        if (wrapped < 0) {
            wrapped += 360.0;
        }
        return wrapped - 180.0;
    }
}
