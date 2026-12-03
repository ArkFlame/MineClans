package com.arkflame.mineclans.holograms;

import java.util.List;
import org.bukkit.Location;
import org.bukkit.entity.Player;

interface HologramBackend {
    default boolean followsViewer() {
        return false;
    }

    Removal show(Player player, Location location, List<String> lines) throws ReflectiveOperationException;

    @FunctionalInterface
    interface Removal {
        void run() throws ReflectiveOperationException;
    }
}
