package com.arkflame.mineclans.holograms;

import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.scheduler.SchedulerProvider;

interface HologramBackend {
    default boolean followsViewer() {
        return false;
    }

    Removal show(Player player, Location location, List<String> lines) throws ReflectiveOperationException;

    /**
     * Runs a viewer-only API call on the player's owning region. The spawn may
     * happen on the target block's region, which is not always the player's on
     * Folia, so the call is deferred to the player's thread when needed.
     */
    static void onViewerRegion(SchedulerProvider scheduler, Player player, Removal action)
            throws ReflectiveOperationException {
        if (scheduler.isOwnedByCurrentRegion(player)) {
            action.run();
            return;
        }
        scheduler.runTaskForEntity(player, () -> {
            try {
                action.run();
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                Logger.getLogger(HologramBackend.class.getName()).log(Level.WARNING,
                        "Could not show clan hologram for viewer", error);
            }
        });
    }

    @FunctionalInterface
    interface Removal {
        void run() throws ReflectiveOperationException;
    }
}
