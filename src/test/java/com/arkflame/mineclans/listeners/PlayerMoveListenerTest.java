package com.arkflame.mineclans.listeners;

import static com.arkflame.mineclans.listeners.BukkitFakes.location;
import static com.arkflame.mineclans.listeners.BukkitFakes.player;
import static com.arkflame.mineclans.listeners.BukkitFakes.world;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.holograms.ViewerHolograms;

/** Move fast path, teleport warmup cancellation and null guards of {@link PlayerMoveListener}. */
public class PlayerMoveListenerTest {

    private final Player player = player(UUID.randomUUID(), false);
    private final World world = world();

    private boolean teleporting;
    private Location teleportStart;
    private int cancels;
    private int notices;
    private int chunkChanges;

    private PlayerMoveListener listener;

    @Before
    public void setUp() {
        listener = new PlayerMoveListener(new PlayerMoveListener.Moves() {
            @Override
            public boolean isTeleporting(Player p) {
                return teleporting;
            }

            @Override
            public Location teleportStart(Player p) {
                return teleportStart;
            }

            @Override
            public boolean cancelTeleport(Player p) {
                if (!teleporting) {
                    return false;
                }
                cancels++;
                teleporting = false;
                return true;
            }

            @Override
            public void teleportCancelledNotice(Player p) {
                notices++;
            }

            @Override
            public void chunkChanged(Player p, Location from, Location to, int fromX, int fromZ, int toX, int toZ) {
                chunkChanges++;
            }
        });
    }

    private PlayerMoveEvent move(Location from, Location to) {
        return new PlayerMoveEvent(player, from, to);
    }

    @Test
    public void sameChunkMoveTakesTheFastPath() {
        // x 1 -> 14 and z 1 -> 2 both stay inside chunk (0, 0)
        listener.onPlayerMove(move(location(world, 1.2, 64, 1.2), location(world, 14.7, 64, 2.4)));

        assertEquals(0, chunkChanges);
        assertEquals(0, cancels);
    }

    @Test
    public void crossingAChunkBorderIsAChunkChange() {
        listener.onPlayerMove(move(location(world, 15.5, 64, 0.5), location(world, 16.5, 64, 0.5)));

        assertEquals(1, chunkChanges);
    }

    @Test
    public void nullDestinationOrOriginIsIgnored() {
        listener.onPlayerMove(move(location(world, 0, 64, 0), null));
        listener.onPlayerMove(move(null, location(world, 16, 64, 0)));

        assertEquals(0, chunkChanges);
        assertEquals(0, cancels);
    }

    @Test
    public void headRotationWhileTeleportingDoesNotCancel() {
        teleporting = true;
        teleportStart = location(world, 0, 64, 0);
        Location here = location(world, 0, 64, 0);

        listener.onPlayerMove(move(here, here));

        assertEquals(0, cancels);
        assertTrue(teleporting);
    }

    @Test
    public void leavingTheOneBlockRadiusCancelsTheTeleportWithNotice() {
        teleporting = true;
        teleportStart = location(world, 0, 64, 0);

        listener.onPlayerMove(move(location(world, 0, 64, 0), location(world, 3, 64, 0)));

        assertEquals(1, cancels);
        assertEquals(1, notices);
        assertFalse(teleporting);
    }

    @Test
    public void movingWithinTheRadiusKeepsTheTeleport() {
        teleporting = true;
        teleportStart = location(world, 0, 64, 0);

        listener.onPlayerMove(move(location(world, 0, 64, 0), location(world, 0.5, 64, 0.5)));

        assertEquals(0, cancels);
        assertTrue(teleporting);
    }

    @Test
    public void damageCancelsAPendingWarmup() {
        teleporting = true;

        listener.onPlayerDamage(new EntityDamageEvent(player, EntityDamageEvent.DamageCause.FALL, 2.0));

        assertEquals(1, cancels);
        assertEquals(1, notices);
    }

    @Test
    public void damageWithoutAWarmupDoesNothing() {
        listener.onPlayerDamage(new EntityDamageEvent(player, EntityDamageEvent.DamageCause.FALL, 2.0));

        assertEquals(0, cancels);
        assertEquals(0, notices);
    }

    // ----- hologram quit and world change -----

    /** Records what the quit and world-change handlers asked the hologram service to do. */
    private static final class RecordingHolograms implements ViewerHolograms {
        final List<UUID> hidden = new ArrayList<>();
        final List<UUID> forgotten = new ArrayList<>();

        @Override
        public void hide(Player player) {
            hidden.add(player.getUniqueId());
        }

        @Override
        public void forget(Player player) {
            forgotten.add(player.getUniqueId());
        }
    }

    private static PlayerMoveListener listenerWith(ViewerHolograms holograms) {
        return new PlayerMoveListener(new PlayerMoveListener.Moves() {
            @Override
            public boolean isTeleporting(Player p) {
                return false;
            }

            @Override
            public Location teleportStart(Player p) {
                return null;
            }

            @Override
            public boolean cancelTeleport(Player p) {
                return false;
            }

            @Override
            public void teleportCancelledNotice(Player p) {
            }

            @Override
            public void chunkChanged(Player p, Location from, Location to, int fromX, int fromZ, int toX, int toZ) {
            }

            @Override
            public ViewerHolograms holograms() {
                return holograms;
            }
        });
    }

    @Test
    public void quitForgetsTheViewerHologramOnceAndDoesNotHideItSeparately() {
        RecordingHolograms holograms = new RecordingHolograms();
        UUID id = UUID.randomUUID();

        listenerWith(holograms).onQuit(new PlayerQuitEvent(player(id, false), "bye"));

        assertEquals(Arrays.asList(id), holograms.forgotten);
        assertTrue(holograms.hidden.isEmpty());
    }

    @Test
    public void worldChangeHidesTheViewerHologram() {
        RecordingHolograms holograms = new RecordingHolograms();
        UUID id = UUID.randomUUID();

        listenerWith(holograms).onWorldChange(new PlayerChangedWorldEvent(player(id, false), world));

        assertEquals(Arrays.asList(id), holograms.hidden);
        assertTrue(holograms.forgotten.isEmpty());
    }

    @Test
    public void quitAndWorldChangeAreNoOpsWithoutAHologramService() {
        listenerWith(null).onQuit(new PlayerQuitEvent(player, "bye"));
        listenerWith(null).onWorldChange(new PlayerChangedWorldEvent(player, world));
    }
}
