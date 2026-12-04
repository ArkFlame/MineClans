package com.arkflame.mineclans.hooks;

import java.util.UUID;

import com.arkflame.mineclans.enums.RelationType;

/**
 * Pure helpers shared by the Dynmap and BlueMap claim markers: marker ids, chunk corners, and colours.
 * Nothing here touches a server, a map plugin or the Bukkit API, so every rule is unit tested.
 */
final class MapMarkers {
    /** Neutral green, the colour Dynmap has always used for a claim with no viewer relation. */
    static final int NEUTRAL_FILL = 0x00FF00;
    static final int ALLY_FILL = 0x33CCFF;
    static final int ENEMY_FILL = 0xCC3333;
    static final int SAME_FACTION_FILL = 0x33CC33;
    /** Prefix of every BlueMap marker set; the world name is appended after it. */
    static final String BLUEMAP_SET_PREFIX = "mineclans_claims_";
    private static final int CHUNK_SIZE = 16;

    private MapMarkers() {
    }

    /** What one claim change does to its marker on a web map. */
    enum MarkerAction {
        /** Delete the marker: the claim was released. */
        REMOVE,
        /** Draw the marker with its owner's name and colour. */
        DRAW,
        /** Change only the colour of an existing marker; there is no owner to name. */
        RESTYLE_ONLY
    }

    /**
     * Decides a claim change. A claim whose owner is not cached cannot be drawn with the owner's name, and the
     * marker already on the map still shows the previous owner, so it is removed rather than left wrong. The next
     * refresh draws it again.
     */
    static MarkerAction claimAction(boolean remove, UUID factionId, boolean ownerCached) {
        if (remove) {
            return MarkerAction.REMOVE;
        }
        if (factionId == null) {
            return MarkerAction.RESTYLE_ONLY;
        }
        return ownerCached ? MarkerAction.DRAW : MarkerAction.REMOVE;
    }

    /** Stable id of one chunk's claim marker. Dynmap has always used this exact form, so it must not change. */
    static String claimMarkerId(int chunkX, int chunkZ, String worldName) {
        return "faction_" + chunkX + "_" + chunkZ + "_" + worldName;
    }

    /**
     * Block-space corners of a chunk as {minX, minZ, maxX, maxZ}. Shifts keep negative chunk coordinates
     * correct: chunk -1 covers blocks -16 to -1, so maxX is exclusive at 0.
     */
    static double[] chunkBounds(int chunkX, int chunkZ) {
        double minX = chunkX << 4;
        double minZ = chunkZ << 4;
        return new double[] {minX, minZ, minX + CHUNK_SIZE, minZ + CHUNK_SIZE};
    }

    /** Colour of a claim for a viewer-relative relation. A null relation keeps the neutral green. */
    static int relationFill(RelationType relation) {
        if (relation == null) {
            return NEUTRAL_FILL;
        }
        switch (relation) {
            case ALLY:
                return ALLY_FILL;
            case ENEMY:
                return ENEMY_FILL;
            case SAME_FACTION:
                return SAME_FACTION_FILL;
            case NEUTRAL:
            default:
                return NEUTRAL_FILL;
        }
    }

    /**
     * One colour per clan, the same for every chunk and every server restart. The hue comes from the clan id;
     * saturation and value are fixed so every clan colour stays readable on a map. A null id is neutral.
     */
    static int clanFill(UUID factionId) {
        if (factionId == null) {
            return NEUTRAL_FILL;
        }
        long bits = factionId.getMostSignificantBits() ^ factionId.getLeastSignificantBits();
        int folded = (int) (bits ^ (bits >>> 32));
        float hue = (folded & 0x7fffffff) % 360;
        return hsvToRgb(hue, 0.75f, 0.95f);
    }

    /** Converts HSV (hue in degrees, saturation and value in 0..1) to a 0xRRGGBB int. */
    static int hsvToRgb(float hue, float saturation, float value) {
        float chroma = value * saturation;
        float sector = (hue % 360f) / 60f;
        float secondary = chroma * (1 - Math.abs(sector % 2 - 1));
        float red;
        float green;
        float blue;
        int index = (int) sector;
        switch (index) {
            case 0: red = chroma; green = secondary; blue = 0; break;
            case 1: red = secondary; green = chroma; blue = 0; break;
            case 2: red = 0; green = chroma; blue = secondary; break;
            case 3: red = 0; green = secondary; blue = chroma; break;
            case 4: red = secondary; green = 0; blue = chroma; break;
            default: red = chroma; green = 0; blue = secondary; break;
        }
        float match = value - chroma;
        return (channel(red + match) << 16) | (channel(green + match) << 8) | channel(blue + match);
    }

    private static int channel(float unit) {
        return Math.min(255, Math.max(0, Math.round(unit * 255f)));
    }

    /**
     * BlueMap marker set id for one world. Only letters, digits, underscore and dash survive, because the id
     * is also used as a map key and in saved marker files.
     */
    static String blueMapSetId(String worldName) {
        StringBuilder id = new StringBuilder(BLUEMAP_SET_PREFIX);
        if (worldName == null) {
            return id.append("unknown").toString();
        }
        for (int i = 0; i < worldName.length(); i++) {
            char character = worldName.charAt(i);
            boolean safe = (character >= 'a' && character <= 'z') || (character >= 'A' && character <= 'Z')
                    || (character >= '0' && character <= '9') || character == '_' || character == '-';
            id.append(safe ? character : '_');
        }
        return id.toString();
    }
}
