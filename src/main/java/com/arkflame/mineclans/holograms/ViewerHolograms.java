package com.arkflame.mineclans.holograms;

import org.bukkit.entity.Player;

/**
 * The hologram operations that a player's world change and quit drive. {@link HologramService} implements it; the
 * player listeners depend on this interface so their decisions can be tested without a running server.
 */
public interface ViewerHolograms {

    /** Removes the player's live hologram, if any. Safe to call repeatedly. */
    void hide(Player player);

    /** Removes the player's hologram and forgets every per-player entry; called when the player leaves the server. */
    void forget(Player player);
}
