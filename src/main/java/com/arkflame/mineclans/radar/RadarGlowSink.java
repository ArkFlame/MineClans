package com.arkflame.mineclans.radar;

import java.util.Set;
import java.util.UUID;

import org.bukkit.entity.Player;

/**
 * Per-viewer team-colour glow for the radar. Every call reaches only one viewer's client, so a glow is visible to that
 * viewer alone. Implementations must never throw: a failing sink turns itself off for the run.
 */
interface RadarGlowSink {
    /** Glows {@code target} in the colour of {@code relation} for {@code viewer}. */
    void show(Player viewer, UUID targetId, String targetName, int targetEntityId, RadarRules.Relation relation);

    /** Stops glowing every target of {@code viewer} that is not in {@code visible}. */
    void retain(Player viewer, Set<UUID> visible);

    /** Drops the per-viewer state when the viewer leaves the radar or the server. */
    void forget(UUID viewerId);
}
