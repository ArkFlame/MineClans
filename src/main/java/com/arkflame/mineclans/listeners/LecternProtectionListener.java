package com.arkflame.mineclans.listeners;

import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;

import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerTakeLecternBookEvent;

/**
 * Taking the book off a lectern is an interaction with the lectern, so inside a claim the player needs the same interact
 * grant as a right-click on it. Owners, allies with the interact switch, truce partners and trusted players pass;
 * enemies, neutral clans and clanless players are denied. Controlled by protection.yml {@code lectern}.
 *
 * <p>Registered only after {@code PlayerTakeLecternBookEvent} is found (1.14+). The client may keep showing the book
 * after a cancel until the next block update, so the server-side denial is the authority.
 */
public final class LecternProtectionListener implements Listener {

    private final BooleanSupplier enabled;
    private final BiPredicate<Player, Block> mayInteract;

    public LecternProtectionListener(BooleanSupplier enabled, BiPredicate<Player, Block> mayInteract) {
        this.enabled = enabled;
        this.mayInteract = mayInteract;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTakeBook(PlayerTakeLecternBookEvent event) {
        if (!enabled.getAsBoolean()) {
            return;
        }
        Block lectern = event.getLectern().getBlock();
        if (!mayInteract.test(event.getPlayer(), lectern)) {
            event.setCancelled(true);
        }
    }
}
