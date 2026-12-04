package com.arkflame.mineclans.events;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import com.arkflame.mineclans.radar.RadarRules;

/**
 * Pure rules for the base-reveal event hint: which clans can be shown and how one hint line reads. No Bukkit types, so
 * the rules are testable without a server. The caller passes only the homes of clans the viewer is not in or allied
 * with, in the viewer's world, read from the clan cache (no database read).
 */
public final class BaseRevealRules {
    /** How many homes the action-bar hint lists. */
    public static final int HINT_COUNT = 3;

    /** How many homes {@code /f events bases} lists. */
    public static final int LIST_COUNT = 10;

    private BaseRevealRules() {
    }

    /** A clan can be revealed only when it has set a home; a clan without one has nothing to point to. */
    public static boolean isRevealable(boolean hasHome) {
        return hasHome;
    }

    /** One hint line: the clan name and the distance to its home in whole blocks, rounded down, never negative. */
    public static String hintLine(String clanName, double distanceBlocks) {
        long blocks = (long) Math.max(0, Math.floor(distanceBlocks));
        return clanName + " home: " + blocks + " blocks";
    }

    /** A clan home in the viewer's world: clan name and horizontal position. */
    public static final class Home {
        public final String clanName;
        public final double x;
        public final double z;

        public Home(String clanName, double x, double z) {
            this.clanName = clanName;
            this.x = x;
            this.z = z;
        }
    }

    /**
     * Lines for the {@code limit} nearest homes, nearest first (name breaks ties). Each line is an arrow from the
     * viewer's yaw, the clan name and the whole-block distance, for example "▲ Wolves 120m". Homes are sorted by distance;
     * this is the cold path for the action-bar hint and the list command, not the radar scan.
     */
    public static List<String> hintLines(List<Home> homes, double viewerX, double viewerZ, float viewerYaw, int limit) {
        List<String> lines = new ArrayList<>();
        if (homes == null || homes.isEmpty() || limit <= 0) {
            return lines;
        }
        List<Home> sorted = new ArrayList<>(homes);
        final double vx = viewerX;
        final double vz = viewerZ;
        Collections.sort(sorted, new Comparator<Home>() {
            @Override
            public int compare(Home a, Home b) {
                int byDistance = Double.compare(distanceSq(a, vx, vz), distanceSq(b, vx, vz));
                return byDistance != 0 ? byDistance : a.clanName.compareTo(b.clanName);
            }
        });
        for (int i = 0; i < sorted.size() && lines.size() < limit; i++) {
            Home home = sorted.get(i);
            double dx = home.x - viewerX;
            double dz = home.z - viewerZ;
            double distance = Math.sqrt(dx * dx + dz * dz);
            String arrow = RadarRules.arrow(RadarRules.arrowIndex(viewerYaw, dx, dz));
            lines.add(arrow + " " + home.clanName + " " + (long) Math.floor(distance) + "m");
        }
        return lines;
    }

    private static double distanceSq(Home home, double x, double z) {
        double dx = home.x - x;
        double dz = home.z - z;
        return dx * dx + dz * dz;
    }
}
