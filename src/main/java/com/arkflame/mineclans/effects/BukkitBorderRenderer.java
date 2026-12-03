package com.arkflame.mineclans.effects;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.utils.particle.ParticleUtil;

/**
 * Fallback renderer that uses Bukkit particles. Every particle is spawned for
 * the viewer only, so other players never see someone else's border.
 */
final class BukkitBorderRenderer implements BorderRenderer {
    private static final String[][] ALIASES = {
            {"VILLAGER_HAPPY", "HAPPY_VILLAGER"},
            {"HAPPY_VILLAGER", "VILLAGER_HAPPY"},
            {"DUST", "REDSTONE", "VILLAGER_HAPPY", "HAPPY_VILLAGER"},
            {"REDSTONE", "DUST", "VILLAGER_HAPPY", "HAPPY_VILLAGER"},
            {"END_ROD", "FIREWORKS_SPARK", "SPARK"},
            {"FLAME", "SMOKE_NORMAL", "SMOKE"}
    };

    private final String[] particleNames;
    private final boolean coloredAvailable;

    BukkitBorderRenderer(String configured) {
        this.particleNames = resolveNames(configured);
        this.coloredAvailable = Dust.available();
    }

    static String[] resolveNames(String configured) {
        String name = configured == null ? "VILLAGER_HAPPY" : configured.trim().toUpperCase();
        if (name.isEmpty()) {
            name = "VILLAGER_HAPPY";
        }
        for (String[] alias : ALIASES) {
            if (alias[0].equals(name)) {
                return alias;
            }
        }
        return new String[] {name};
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public void draw(Player viewer, List<BorderGeometry.Point> points, double y, BorderRelation relation,
            BorderPalette palette) {
        if (points.isEmpty()) {
            return;
        }
        if (coloredAvailable && Dust.spawn(viewer, points, y, palette.dust(relation))) {
            return;
        }
        World world = viewer.getWorld();
        for (BorderGeometry.Point point : points) {
            ParticleUtil.spawnParticle(viewer, new Location(world, point.x, y, point.z), 1, particleNames);
        }
    }

    @Override
    public void clear(Player viewer) {
        // Bukkit particles are transient, nothing to undo.
    }

    @Override
    public void clearAll() {
    }

    @Override
    public void shutdown() {
    }

    /**
     * Coloured dust is only available on 1.9+, and its enum name and data type
     * changed over the years. Everything is reflective so loading this class
     * on 1.8 never touches {@code org.bukkit.Particle}.
     */
    private static final class Dust {
        private static final Object PARTICLE;
        private static final Method OFFSET_METHOD;
        private static final Method DATA_METHOD;
        private static final Constructor<?> OPTIONS;
        private static final Method COLOR;

        static {
            Object particle = null;
            Method offset = null;
            Method data = null;
            Constructor<?> options = null;
            Method color = null;
            try {
                Class<?> particleClass = Class.forName("org.bukkit.Particle");
                particle = enumValue(particleClass, "DUST");
                if (particle == null) {
                    particle = enumValue(particleClass, "REDSTONE");
                }
                Class<?> locationClass = Class.forName("org.bukkit.Location");
                for (Method method : Player.class.getMethods()) {
                    if (!"spawnParticle".equals(method.getName()) || method.getParameterTypes().length == 0
                            || method.getParameterTypes()[0] != particleClass) {
                        continue;
                    }
                    Class<?>[] types = method.getParameterTypes();
                    if (types.length == 7 && types[1] == locationClass) {
                        offset = method;
                    } else if (types.length == 8 && types[1] == locationClass) {
                        data = method;
                    }
                }
                Class<?> optionsClass = Class.forName("org.bukkit.Particle$DustOptions");
                options = optionsClass.getConstructor(Class.forName("org.bukkit.Color"), float.class);
                color = Class.forName("org.bukkit.Color").getMethod("fromRGB", int.class);
            } catch (Throwable ignored) {
                particle = null;
            }
            PARTICLE = particle;
            OFFSET_METHOD = offset;
            DATA_METHOD = data;
            OPTIONS = options;
            COLOR = color;
        }

        private static Object enumValue(Class<?> type, String name) {
            try {
                return type.getMethod("valueOf", String.class).invoke(null, name);
            } catch (Throwable ignored) {
                return null;
            }
        }

        static boolean available() {
            return PARTICLE != null && (OFFSET_METHOD != null || (DATA_METHOD != null && OPTIONS != null && COLOR != null));
        }

        static boolean spawn(Player viewer, List<BorderGeometry.Point> points, double y, float[] rgb) {
            if (!available()) {
                return false;
            }
            World world = viewer.getWorld();
            try {
                for (BorderGeometry.Point point : points) {
                    Location location = new Location(world, point.x, y, point.z);
                    if (DATA_METHOD != null && OPTIONS != null && COLOR != null) {
                        Object color = COLOR.invoke(null, rgb(rgb));
                        Object options = OPTIONS.newInstance(color, 1.0f);
                        DATA_METHOD.invoke(viewer, PARTICLE, location, 1, 0.0, 0.0, 0.0, 0.0, options);
                    } else {
                        OFFSET_METHOD.invoke(viewer, PARTICLE, location, 0, (double) rgb[0], (double) rgb[1],
                                (double) rgb[2], 1.0);
                    }
                }
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }

        private static int rgb(float[] values) {
            int red = Math.round(Math.max(0.0f, Math.min(1.0f, values[0])) * 255.0f);
            int green = Math.round(Math.max(0.0f, Math.min(1.0f, values[1])) * 255.0f);
            int blue = Math.round(Math.max(0.0f, Math.min(1.0f, values[2])) * 255.0f);
            return (red << 16) | (green << 8) | blue;
        }
    }
}
