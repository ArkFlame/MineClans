package com.arkflame.mineclans.holograms;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.Test;

import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.scheduler.SchedulerProvider;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;

/**
 * Viewer lifecycle of {@link HologramService}: quit, world change, replacement and the per-viewer maps. Backend and
 * scheduler are recording stand-ins built on {@link Proxy}; no server and no Mockito.
 */
public class HologramViewerLifecycleTest {

    private static final World WORLD = world();

    private final AtomicInteger shows = new AtomicInteger();
    private final AtomicInteger removals = new AtomicInteger();
    /** Every task the service handed to the scheduler, so tests can fire timers after quit. */
    private final List<Runnable> timers = new ArrayList<>();
    private final HologramService.Claim claim = new HologramService.Claim(UUID.randomUUID(), "world", 0, 0);
    private final List<String> lines = Arrays.asList("<clan>");

    private final HologramBackend backend = (player, location, text) -> {
        shows.incrementAndGet();
        return () -> removals.incrementAndGet();
    };

    private final HologramService service = new HologramService(null, scheduler(), backend, lines);

    private SchedulerProvider scheduler() {
        return (SchedulerProvider) Proxy.newProxyInstance(SchedulerProvider.class.getClassLoader(),
                new Class<?>[] {SchedulerProvider.class}, (proxy, method, args) -> {
                    String name = method.getName();
                    if (name.startsWith("runTask") && args != null) {
                        for (Object arg : args) {
                            if (arg instanceof Runnable) {
                                timers.add((Runnable) arg);
                                break;
                            }
                        }
                        return handle();
                    }
                    if (name.startsWith("isOwnedByCurrentRegion")) {
                        return true;
                    }
                    return defaultValue(method, proxy, args);
                });
    }

    private static ScheduledTaskHandle handle() {
        return (ScheduledTaskHandle) Proxy.newProxyInstance(ScheduledTaskHandle.class.getClassLoader(),
                new Class<?>[] {ScheduledTaskHandle.class},
                (proxy, method, args) -> defaultValue(method, proxy, args));
    }

    private static Object defaultValue(Method method, Object proxy, Object[] args) {
        switch (method.getName()) {
            case "equals":
                return proxy == args[0];
            case "hashCode":
                return System.identityHashCode(proxy);
            case "toString":
                return "fake";
            default:
                break;
        }
        Class<?> type = method.getReturnType();
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        return null;
    }

    private static World world() {
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[] {World.class},
                (proxy, method, args) -> "getName".equals(method.getName()) ? "world"
                        : defaultValue(method, proxy, args));
    }

    /** A player that reports its own online state, so tests can take them offline. */
    private static Player player(UUID id, AtomicBoolean online) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getUniqueId":
                            return id;
                        case "isOnline":
                            return online.get();
                        case "getWorld":
                            return WORLD;
                        case "getLocation":
                        case "getEyeLocation":
                            return spotAt();
                        default:
                            return defaultValue(method, proxy, args);
                    }
                });
    }

    private static Location spotAt() {
        return new Location(WORLD, 5, 64, 5);
    }

    private Player viewer() {
        return player(UUID.randomUUID(), new AtomicBoolean(true));
    }

    private void runTimers() {
        for (Runnable timer : new ArrayList<>(timers)) {
            timer.run();
        }
    }

    // ----- quit -----

    @Test
    public void viewerQuitRemovesTheirHologramExactlyOnce() {
        Player p = viewer();
        service.spawn(p, spotAt(), lines, claim);
        assertEquals(1, service.activeCount());

        service.forget(p);
        assertEquals("quit removes the hologram", 1, removals.get());
        assertEquals(0, service.activeCount());

        runTimers();
        service.hide(p);
        service.forget(p);
        assertEquals("the timer, a repeat hide and a repeat forget do not remove it again", 1, removals.get());
    }

    @Test
    public void quitLeavesNoPerViewerStateBehind() {
        Player p = viewer();
        assertTrue("first throttle claim is granted", service.claimThrottle(p));
        assertFalse("a second claim inside the window is refused", service.claimThrottle(p));
        service.spawn(p, spotAt(), lines, claim);

        service.forget(p);

        assertEquals("no live hologram after quit", 0, service.activeCount());
        assertEquals("no throttle entry after quit", 0, service.throttledCount());
    }

    @Test
    public void rapidJoinAndQuitDoesNotThrowAndLeavesNothingBehind() {
        for (int i = 0; i < 500; i++) {
            Player p = viewer();
            service.spawn(p, spotAt(), lines, claim);
            service.claimThrottle(p);
            service.forget(p);
        }

        assertEquals(500, removals.get());
        assertEquals(0, service.activeCount());
        assertEquals(0, service.throttledCount());
    }

    @Test
    public void offlineViewerGetsNoThrottleEntry() {
        Player gone = player(UUID.randomUUID(), new AtomicBoolean(false));
        service.show(gone, new Faction(UUID.randomUUID()));

        assertEquals("a player who already left is not tracked", 0, service.throttledCount());
        assertEquals(0, shows.get());
    }

    // ----- world change -----

    @Test
    public void worldChangeHidesTheHologramAndTheNextShowIsFresh() {
        Player p = viewer();
        service.spawn(p, spotAt(), lines, claim);

        service.hide(p);
        assertEquals(1, removals.get());
        assertEquals(0, service.activeCount());

        service.spawn(p, spotAt(), lines, claim);
        assertEquals(2, shows.get());
        assertEquals(1, service.activeCount());

        service.forget(p);
        assertEquals(2, removals.get());
        assertEquals(0, service.activeCount());
    }

    @Test
    public void replacingAViewersHologramRemovesThePreviousOneOnce() {
        Player p = viewer();
        service.spawn(p, spotAt(), lines, claim);
        service.spawn(p, spotAt(), lines, claim);

        assertEquals("the first hologram is removed when replaced", 1, removals.get());
        assertEquals(1, service.activeCount());

        service.forget(p);
        assertEquals(2, removals.get());
        assertEquals(0, service.activeCount());
    }
}
