package com.arkflame.mineclans.commands.subcommands;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.arkflame.mineclans.enums.RelationType;

/** Pure radius, distance, colour and grouping rules for /factions nearby. */
final class NearbyFormat {
    private static final Comparator<Entry> BY_DISTANCE = new Comparator<Entry>() {
        @Override
        public int compare(Entry a, Entry b) {
            return Double.compare(a.distance, b.distance);
        }
    };

    private NearbyFormat() {
    }

    /** One nearby player as shown in the list. */
    static final class Entry {
        final String playerName;
        final double distance;
        final String factionName;
        final String colorCode;

        Entry(String playerName, double distance, String factionName, String colorCode) {
            this.playerName = playerName;
            this.distance = distance;
            this.factionName = factionName;
            this.colorCode = colorCode;
        }
    }

    /** Players of one clan, nearest first; {@code colorCode} is the nearest player's colour. */
    static final class Group {
        final String factionName;
        final String colorCode;
        final List<Entry> players;

        Group(String factionName, String colorCode, List<Entry> players) {
            this.factionName = factionName;
            this.colorCode = colorCode;
            this.players = players;
        }
    }

    /** Radius in chunks from the command text; missing, non-numeric or below 1 gives the fallback. */
    static int parseRadius(String text, int fallback) {
        if (text == null) {
            return fallback;
        }
        try {
            int radius = Integer.parseInt(text);
            return radius < 1 ? fallback : radius;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** True when both chunk coordinates are within {@code radius} chunks on each axis. */
    static boolean inRadius(int playerChunkX, int playerChunkZ, int targetChunkX, int targetChunkZ, int radius) {
        return Math.abs(targetChunkX - playerChunkX) <= radius && Math.abs(targetChunkZ - playerChunkZ) <= radius;
    }

    /** Planar distance between two points on the X and Z axes. */
    static double distance(double x1, double z1, double x2, double z2) {
        return Math.sqrt(Math.pow(x2 - x1, 2) + Math.pow(z2 - z1, 2));
    }

    /** One decimal place, the way the list prints distances (no formatter allocation). */
    static String distanceText(double distance) {
        return String.valueOf(Math.round(distance * 10) / 10.0);
    }

    /**
     * Colour code for a listed player's clan relative to the viewer's clan: green for the same
     * clan, aqua for allies, red for enemies, grey otherwise (or when either side has no clan).
     */
    static String colorFor(boolean hasTarget, boolean hasOwn, boolean sameFaction, RelationType relation) {
        if (!hasTarget || !hasOwn) {
            return "&7";
        }
        if (sameFaction) {
            return "&a";
        }
        if (relation == RelationType.ALLY) {
            return "&b";
        }
        if (relation == RelationType.ENEMY) {
            return "&c";
        }
        return "&7";
    }

    /** Groups entries by clan name (names ascending), each group sorted nearest first. */
    static List<Group> group(List<Entry> entries) {
        Map<String, List<Entry>> byFaction = new HashMap<>();
        for (Entry entry : entries) {
            List<Entry> bucket = byFaction.get(entry.factionName);
            if (bucket == null) {
                bucket = new ArrayList<>();
                byFaction.put(entry.factionName, bucket);
            }
            bucket.add(entry);
        }
        List<String> names = new ArrayList<>(byFaction.keySet());
        Collections.sort(names);
        List<Group> groups = new ArrayList<>(names.size());
        for (String name : names) {
            List<Entry> players = byFaction.get(name);
            Collections.sort(players, BY_DISTANCE);
            groups.add(new Group(name, players.get(0).colorCode, players));
        }
        return groups;
    }
}
