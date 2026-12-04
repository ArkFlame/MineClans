package com.arkflame.mineclans.effects;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.utils.particle.ParticleUtil;

/**
 * Fallback renderer that uses Bukkit particles. Every particle is spawned for
 * the viewer only, so other players never see someone else's border.
 */
final class BukkitBorderRenderer implements BorderRenderer {
    private static final Logger LOGGER = Logger.getLogger(BukkitBorderRenderer.class.getName());
    /** One log line per distinct failure, for the life of the JVM: a failure on every tick must not spam the console. */
    static final FailureLatch FAILURES = new FailureLatch(LOGGER);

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
     * Logs each distinct failure at most once. {@link #report} returns true only on the call that logged, so a caller
     * can tell a first failure from a repeat.
     */
    static final class FailureLatch {
        private final Logger logger;
        private final Set<String> reported = ConcurrentHashMap.newKeySet();

        FailureLatch(Logger logger) {
            this.logger = logger;
        }

        boolean report(Level level, String key, String message, Throwable cause) {
            if (!reported.add(key)) {
                return false;
            }
            logger.log(level, message + " (" + key + ")", cause);
            return true;
        }

        /** How many distinct failures have been logged so far. */
        int distinctFailures() {
            return reported.size();
        }
    }

    /**
     * The exception class that identifies a failure, unwrapping the one reflection adds. The message is left out on
     * purpose: it often carries per-tick data, and a key that changes every tick would never be latched.
     */
    static String key(Throwable failure) {
        Throwable cause = failure instanceof InvocationTargetException && failure.getCause() != null
                ? failure.getCause() : failure;
        return cause.getClass().getName();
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
            } catch (ReflectiveOperationException | LinkageError | SecurityException failure) {
                // Expected on 1.8, where org.bukkit.Particle does not exist: the plain particle path is used.
                particle = null;
                FAILURES.report(Level.FINE, "dust-init:" + key(failure),
                        "Coloured border particles are not available on this server", failure);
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
            } catch (ReflectiveOperationException failure) {
                // Enum names differ across versions (DUST or REDSTONE); a missing name is normal, so it is FINE.
                FAILURES.report(Level.FINE, "enum:" + name, "Particle " + name + " is not on this server", failure);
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
            } catch (ReflectiveOperationException | IllegalArgumentException failure) {
                // The server refused the coloured particle; this viewer gets plain particles for this tick.
                FAILURES.report(Level.WARNING, "dust-spawn:" + key(failure),
                        "Coloured border particles failed; falling back to plain particles", failure);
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
