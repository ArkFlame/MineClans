package com.arkflame.mineclans.effects;

import org.bukkit.entity.Player;

/** Sends or removes a client-side glowing outline for one viewer. */
interface GlowRenderer {
    boolean available();

    /** Applies a glowing outline to {@code target}, visible to {@code viewer} only. */
    void glow(Player viewer, Player target, int durationTicks);

    void shutdown();
}
