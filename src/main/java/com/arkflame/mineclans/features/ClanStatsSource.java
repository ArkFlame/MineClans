package com.arkflame.mineclans.features;

import java.util.UUID;

/**
 * The numbers the clan reports read, keyed by clan id. The live implementation reads the plugin on the
 * database executor; tests supply fixed values. {@link #resolve} returns null when no clan matches the text.
 */
public interface ClanStatsSource {

    UUID resolve(String text);

    String displayName(UUID clanId);

    int members(UUID clanId);

    int online(UUID clanId);

    int kills(UUID clanId);

    int level(UUID clanId);

    double bank(UUID clanId);

    int chunks(UUID clanId);

    int power(UUID clanId);

    /** Tasks completed by the clan (the TASKS counter). Zero unless a source reads the task table. */
    default int tasks(UUID clanId) {
        return 0;
    }
}
