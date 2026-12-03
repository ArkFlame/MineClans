package com.arkflame.mineclans.holograms;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.scheduler.SchedulerProvider;

final class FancyHologramsBackend implements HologramBackend {
    private final SchedulerProvider scheduler;
    private final Object manager;
    private final Object manual;
    private final Constructor<?> textData;
    private final Method setText;
    private final Method setPersistent;
    private final Method setVisibility;
    private final Method create;
    private final Method add;
    private final Method remove;
    private final Method addViewer;
    private final Method removeViewers;
    private final Method updateViewer;

    FancyHologramsBackend(ClassLoader loader, SchedulerProvider scheduler) throws ReflectiveOperationException {
        this.scheduler = scheduler;
        String api = "de.oliver.fancyholograms.api.";
        Class<?> plugin = loader.loadClass(api + "FancyHologramsPlugin");
        Method getManager = plugin.getMethod("getHologramManager");
        manager = getManager.invoke(plugin.getMethod("get").invoke(null));
        Class<?> managerType = getManager.getReturnType();
        Class<?> data = loader.loadClass(api + "data.HologramData");
        Class<?> text = loader.loadClass(api + "data.TextHologramData");
        Class<?> visibility = loader.loadClass(api + "data.property.Visibility");
        Class<?> viewers = loader.loadClass(visibility.getName() + "$ManualVisibility");
        manual = visibility.getField("MANUAL").get(null);
        textData = text.getConstructor(String.class, Location.class);
        setText = text.getMethod("setText", List.class);
        setPersistent = data.getMethod("setPersistent", boolean.class);
        setVisibility = data.getMethod("setVisibility", visibility);
        create = managerType.getMethod("create", data);
        Class<?> hologram = create.getReturnType();
        add = managerType.getMethod("addHologram", hologram);
        remove = managerType.getMethod("removeHologram", hologram);
        addViewer = viewers.getMethod("addDistantViewer", hologram, UUID.class);
        removeViewers = viewers.getMethod("remove", hologram);
        updateViewer = hologram.getMethod("forceUpdateShownStateFor", Player.class);
    }

    @Override
    public Removal show(Player player, Location location, List<String> lines) throws ReflectiveOperationException {
        Object data = textData.newInstance("mineclans_" + UUID.randomUUID(), location);
        setText.invoke(data, lines);
        setPersistent.invoke(data, false);
        setVisibility.invoke(data, manual);
        Object hologram = create.invoke(manager, data);
        Removal cleanup = () -> {
            try {
                remove.invoke(manager, hologram);
            } finally {
                removeViewers.invoke(null, hologram);
            }
        };
        try {
            addViewer.invoke(null, hologram, player.getUniqueId());
            add.invoke(manager, hologram);
            if (scheduler.isOwnedByCurrentRegion(player)) {
                updateViewer.invoke(hologram, player);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            try {
                cleanup.run();
            } catch (ReflectiveOperationException suppressed) {
                failure.addSuppressed(suppressed);
            }
            throw failure;
        }
        return cleanup;
    }
}
