package com.arkflame.mineclans.utils.particle;

import org.bukkit.Bukkit;
import org.bukkit.Effect;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class ParticleUtil {

    private static final Map<String, Boolean> classExistsCache = new ConcurrentHashMap<>();

    /** Marker stored for names that resolve to neither a Particle nor an Effect. */
    private static final Object NO_MATCH = new Object();

    /**
     * Resolved Particle/Effect per name. Particle and Effect lookups throw on a miss, and
     * spawning runs per particle, so each name is resolved (and any miss counted) only once.
     */
    private static final Map<String, Object> resolvedCache = new ConcurrentHashMap<>();

    /** org.bukkit.Particle is 1.9+. Looked up by name so 1.8 never resolves it in an instanceof check. */
    private static final Class<?> PARTICLE_TYPE = optionalClass("org.bukkit.Particle");

    private static Class<?> optionalClass(String className) {
        try {
            return Class.forName(className);
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }
    }

    /** True for a Particle. Safe on 1.8, where the class is missing and nothing is ever a Particle. */
    static boolean isParticle(Object value) {
        return PARTICLE_TYPE != null && PARTICLE_TYPE.isInstance(value);
    }

    private static boolean doesClassExist(String className) {
        return classExistsCache.computeIfAbsent(className, key -> {
            try {
                Class.forName(key);
                return true;
            } catch (ClassNotFoundException e) {
                return false;
            }
        });
    }

    public static boolean spawnParticle(Player player, Location location, String name, int count, double offsetX,
            double offsetY,
            double offsetZ, int extra) {
        if (PacketParticleUtil.spawnParticle(player, location, name, count, offsetX, offsetY, offsetZ, extra)) {
            return true;
        }

        Object particleOrEffect = getParticleOrEffect(name);

        if (particleOrEffect == null) {
            return false;
        }

        if (isParticle(particleOrEffect)) {
            player.spawnParticle((Particle) particleOrEffect, location, count, offsetX, offsetY, offsetZ, extra);
            return true;
        } else if (particleOrEffect instanceof Effect) {
            for (int i = 0; i < count; i++) {
                player.playEffect(location, (Effect) particleOrEffect, extra);
            }
            return true;
        }
        return false;
    }

    public static void spawnParticle(Location location, String name, int count, double offsetX, double offsetY,
            double offsetZ, int extra) {
        Object particleOrEffect = getParticleOrEffect(name);

        if (particleOrEffect == null)
            return;

        if (isParticle(particleOrEffect)) {
            try {
                location.getWorld().spawnParticle((Particle) particleOrEffect, location, count, offsetX, offsetY,
                        offsetZ, extra);
            } catch (Exception e) {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    if (player.getWorld().equals(location.getWorld())) {
                        player.spawnParticle((Particle) particleOrEffect, location, count, offsetX, offsetY,
                                offsetZ, extra);
                    }
                }
            }
        } else if (particleOrEffect instanceof Effect) {
            try {
                for (int i = 0; i < count; i++) {
                    location.getWorld().playEffect(location, (Effect) particleOrEffect, extra);
                }
            } catch (Exception e) {
                // Ignore
            }
        }
    }

    public static void generateSpiral(Location center, String name, double radius, double height, int loops,
            int points) {
        for (int i = 0; i < loops * points; i++) {
            double angle = 2 * Math.PI * i / points;
            double x = radius * Math.cos(angle);
            double z = radius * Math.sin(angle);
            double y = height * i / (loops * points);

            Location particleLocation = center.clone().add(x, y, z);
            spawnParticle(particleLocation, name, 1, 0, 0, 0, 0);
        }
    }

    public static void generatePerimeter(Location loc1, Location loc2, String name, int count) {
        // Ensure loc1 is the top-left and loc2 is the bottom-right
        double minX = Math.min(loc1.getX(), loc2.getX());
        double maxX = Math.max(loc1.getX(), loc2.getX());
        double minZ = Math.min(loc1.getZ(), loc2.getZ());
        double maxZ = Math.max(loc1.getZ(), loc2.getZ());

        // Calculate step size for x and z directions
        double stepX = (maxX - minX) / count;
        double stepZ = (maxZ - minZ) / count;

        // Generate perimeter by creating four edges
        // Top edge
        for (int i = 0; i <= count; i++) {
            Location particleLocation = new Location(loc1.getWorld(), minX + (stepX * i), loc1.getY(), minZ);
            spawnParticle(particleLocation, name, 1, 0, 0, 0, 0);
        }

        // Right edge
        for (int i = 0; i <= count; i++) {
            Location particleLocation = new Location(loc1.getWorld(), maxX + 1, loc1.getY(), minZ + (stepZ * i));
            spawnParticle(particleLocation, name, 1, 0, 0, 0, 0);
        }

        // Bottom edge
        for (int i = 0; i <= count; i++) {
            Location particleLocation = new Location(loc1.getWorld(), maxX - (stepX * i), loc1.getY(), maxZ + 1);
            spawnParticle(particleLocation, name, 1, 0, 0, 0, 0);
        }

        // Left edge
        for (int i = 0; i <= count; i++) {
            Location particleLocation = new Location(loc1.getWorld(), minX, loc1.getY(), maxZ - (stepZ * i));
            spawnParticle(particleLocation, name, 1, 0, 0, 0, 0);
        }
    }

    public static void generateCircle(Location center, String name, double radius, int points) {
        for (int i = 0; i < points; i++) {
            double angle = 2 * Math.PI * i / points;
            double x = radius * Math.cos(angle);
            double z = radius * Math.sin(angle);

            Location particleLocation = center.clone().add(x, 0, z);
            spawnParticle(particleLocation, name, 1, 0, 0, 0, 0);
        }
    }

    public static void generateLine(Location loc1, Location loc2, String name, int count) {
        Vector direction = loc2.toVector().subtract(loc1.toVector());
        double distance = loc1.distance(loc2);
        Vector step = direction.normalize().multiply(distance / count);

        for (int i = 0; i <= count; i++) {
            Location particleLocation = loc1.clone().add(step.clone().multiply(i));
            spawnParticle(particleLocation, name, 1, 0, 0, 0, 0);
        }
    }

    public static Object getParticleOrEffect(String... names) {
        for (String name : names) {
            if (name == null)
                continue; // Skip null names

            Object resolved = resolvedCache.computeIfAbsent(name, ParticleUtil::resolve);
            if (resolved != NO_MATCH) {
                return resolved;
            }
        }

        return null; // Return null if no valid name is found
    }

    private static Object resolve(String name) {
        if (doesClassExist("org.bukkit.Particle")) {
            try {
                return Particle.valueOf(name); // Attempt to get Particle
            } catch (IllegalArgumentException ignored) {
            }
        }

        try {
            return Effect.valueOf(name); // Attempt to get Effect
        } catch (IllegalArgumentException ignored) {
            // Name is neither a Particle nor an Effect on this server
        }
        return NO_MATCH;
    }

    public static void spawnParticle(Player player, Location loc, int count, String... particleTypes) {
        for (String particleType : particleTypes) {
            if (spawnParticle(player, loc, particleType, count, 0, 0, 0, 0)) {
                break;
            }
        }
    }
}
