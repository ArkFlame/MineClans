package com.arkflame.mineclans.holograms;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.scheduler.SchedulerProvider;

final class DecentHologramsBackend implements HologramBackend {
    private final SchedulerProvider scheduler;
    private final Method create;
    private final Method setLines;
    private final Method setDefaultVisible;
    private final Method showPlayer;
    private final Method show;
    private final Method remove;

    DecentHologramsBackend(ClassLoader loader, SchedulerProvider scheduler) throws ReflectiveOperationException {
        this.scheduler = scheduler;
        Class<?> api = loader.loadClass("eu.decentsoftware.holograms.api.DHAPI");
        create = api.getMethod("createHologram", String.class, Location.class, boolean.class);
        Class<?> hologram = create.getReturnType();
        setLines = api.getMethod("setHologramLines", hologram, List.class);
        setDefaultVisible = hologram.getMethod("setDefaultVisibleState", boolean.class);
        showPlayer = hologram.getMethod("setShowPlayer", Player.class);
        show = hologram.getMethod("show", Player.class, int.class);
        remove = api.getMethod("removeHologram", String.class);
    }

    @Override
    public Removal show(Player player, Location location, List<String> lines) throws ReflectiveOperationException {
        String name = "mineclans_" + UUID.randomUUID();
        Object hologram = create.invoke(null, name, location, false);
        try {
            setDefaultVisible.invoke(hologram, false);
            setLines.invoke(null, hologram, lines);
            showPlayer.invoke(hologram, player);
            if (scheduler.isOwnedByCurrentRegion(player)) {
                show.invoke(hologram, player, 0);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            try {
                remove.invoke(null, name);
            } catch (ReflectiveOperationException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
        return () -> remove.invoke(null, name);
    }
}
