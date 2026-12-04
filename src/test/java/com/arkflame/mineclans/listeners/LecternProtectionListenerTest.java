package com.arkflame.mineclans.listeners;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Proxy;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiPredicate;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Lectern;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTakeLecternBookEvent;
import org.junit.Test;

/** Lectern book protection with the shared Proxy fakes and a stub decision. */
public class LecternProtectionListenerTest {

    private static final UUID TAKER_ID = UUID.fromString("00000000-0000-0000-0000-00000000000b");

    private static Lectern lecternAt(Block block) {
        return (Lectern) Proxy.newProxyInstance(Lectern.class.getClassLoader(), new Class<?>[] {Lectern.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getBlock":
                            return block;
                        case "toString":
                            return "fake-lectern";
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        default:
                            return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                    }
                });
    }

    private static PlayerTakeLecternBookEvent take(Block block) {
        Player taker = BukkitFakes.player(TAKER_ID, false);
        return new PlayerTakeLecternBookEvent(taker, lecternAt(block));
    }

    @Test
    public void deniedPlayerCannotTakeTheBookAndTheDecisionSeesTheLecternBlock() {
        AtomicBoolean asked = new AtomicBoolean();
        Block lectern = BukkitFakes.block(10, 70, 10, Material.LECTERN);
        BiPredicate<Player, Block> deny = (player, block) -> {
            asked.set(block == lectern);
            return false;
        };
        PlayerTakeLecternBookEvent event = take(lectern);
        new LecternProtectionListener(() -> true, deny).onTakeBook(event);
        assertTrue(asked.get());
        assertTrue(event.isCancelled());
    }

    @Test
    public void allowedPlayerTakesTheBook() {
        PlayerTakeLecternBookEvent event = take(BukkitFakes.block(11, 70, 11, Material.LECTERN));
        new LecternProtectionListener(() -> true, (player, block) -> true).onTakeBook(event);
        assertFalse(event.isCancelled());
    }

    @Test
    public void lecternSwitchOffAllowsEveryTake() {
        PlayerTakeLecternBookEvent event = take(BukkitFakes.block(12, 70, 12, Material.LECTERN));
        new LecternProtectionListener(() -> false, (player, block) -> false).onTakeBook(event);
        assertFalse(event.isCancelled());
    }
}
