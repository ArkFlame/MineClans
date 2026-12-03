package com.arkflame.mineclans.effects;

import java.util.List;

import org.bukkit.entity.Player;

/** Sends or removes a claim border for one viewer. */
public interface BorderRenderer {
    boolean available();

    /**
     * Draws one chunk border. Called on the viewer's owning thread.
     */
    void draw(Player viewer, List<BorderGeometry.Point> points, double y, BorderRelation relation,
            BorderPalette palette);

    /** Clears any lingering client-side state for the viewer. */
    void clear(Player viewer);

    void clearAll();

    void shutdown();
}
