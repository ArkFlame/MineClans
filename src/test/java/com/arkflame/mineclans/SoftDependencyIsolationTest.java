package com.arkflame.mineclans;

import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;
import org.junit.Test;

/**
 * Loads MineClans core classes on the startup path in a classloader that hides every soft-dependency package.
 * A server without PlaceholderAPI, Vault, ProtocolLib, Dynmap, PacketEvents, the hologram plugins, WorldGuard or
 * Jedis must still initialize these classes. Any {@link NoClassDefFoundError} in the init chain is a violation.
 */
public class SoftDependencyIsolationTest {

    /** Packages that belong to soft dependencies (plugin.yml softdepend) or to optional libraries. */
    static final String[] HIDDEN_PACKAGES = {
        "me.clip.placeholderapi.",              // PlaceholderAPI
        "net.milkbowl.vault.",                  // Vault
        "com.comphenix.protocol.",              // ProtocolLib
        "org.dynmap.",                          // Dynmap
        "com.github.retrooper.packetevents.",   // PacketEvents
        "io.github.retrooper.packetevents.",    // PacketEvents (adventure bridge)
        "de.oliver.fancyholograms.",            // FancyHolograms
        "eu.decentsoftware.holograms.",         // DecentHolograms
        "com.sk89q.",                           // WorldGuard
        "de.bluecolored.bluemap.",              // BlueMap (reflective use only, must never link)
        "redis.clients.jedis.",                 // Redis client
    };

    /** One real class per hidden package that is on the test classpath, used to prove the filter hides it. */
    static final String[] PRESENT_SAMPLES = {
        "net.milkbowl.vault.economy.Economy",
        "me.clip.placeholderapi.PlaceholderAPI",
        "com.comphenix.protocol.ProtocolLibrary",
        "org.dynmap.markers.MarkerAPI",
        "com.github.retrooper.packetevents.PacketEvents",
        "redis.clients.jedis.Jedis",
    };

    /** Core classes on the plugin.yml main class startup path: onEnable wiring, hooks, services and listeners. */
    static final String[] STARTUP_CORE_CLASSES = {
        "com.arkflame.mineclans.MineClans",
        "com.arkflame.mineclans.hooks.ProtocolLibHook",
        "com.arkflame.mineclans.hooks.DynmapIntegration",
        "com.arkflame.mineclans.hooks.WorldGuardReflectionUtil",
        "com.arkflame.mineclans.hooks.BlueMapIntegration",
        "com.arkflame.mineclans.hooks.MapMarkers",
        "com.arkflame.mineclans.hooks.DynmapMarkerBatch",
        "com.arkflame.mineclans.holograms.HologramService",
        "com.arkflame.mineclans.effects.BorderService",
        "com.arkflame.mineclans.effects.GlowService",
        "com.arkflame.mineclans.providers.redis.RedisProvider",
        "com.arkflame.mineclans.providers.DatabaseProvider",
        "com.arkflame.mineclans.providers.DatabaseExecutor",
        "com.arkflame.mineclans.services.UpgradesService",
        "com.arkflame.mineclans.services.CreationFeeService",
        "com.arkflame.mineclans.listeners.ChatListener",
        "com.arkflame.mineclans.commands.FactionsCommand",
    };

    /** Child-first for MineClans classes, hides the soft-dependency packages, parent-first for everything else. */
    static final class HidingClassLoader extends URLClassLoader {
        private static final String OWN_PACKAGE = "com.arkflame.mineclans.";

        HidingClassLoader(URL[] urls, ClassLoader parent) {
            super(urls, parent);
        }

        static boolean isHidden(String name) {
            for (String prefix : HIDDEN_PACKAGES) {
                if (name.startsWith(prefix)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            synchronized (getClassLoadingLock(name)) {
                if (isHidden(name)) {
                    throw new ClassNotFoundException(name + " (hidden soft dependency)");
                }
                Class<?> loaded = findLoadedClass(name);
                if (loaded == null) {
                    if (name.startsWith(OWN_PACKAGE)) {
                        try {
                            loaded = findClass(name);
                        } catch (ClassNotFoundException notOwnCode) {
                            loaded = super.loadClass(name, false);
                        }
                    } else {
                        loaded = super.loadClass(name, false);
                    }
                }
                if (resolve) {
                    resolveClass(loaded);
                }
                return loaded;
            }
        }
    }

    private static URL mineClassesLocation() {
        return MineClans.class.getProtectionDomain().getCodeSource().getLocation();
    }

    private static HidingClassLoader hidingLoader() {
        return new HidingClassLoader(new URL[] {mineClassesLocation()}, MineClans.class.getClassLoader());
    }

    private static boolean causedByNoClassDefFound(Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof NoClassDefFoundError) {
                return true;
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        return false;
    }

    @Test
    public void filterReallyHidesEverySoftDependencyPackage() throws Exception {
        HidingClassLoader loader = hidingLoader();
        for (String sample : PRESENT_SAMPLES) {
            // The sample must exist on the test classpath, otherwise the hiding check proves nothing.
            Class.forName(sample, false, MineClans.class.getClassLoader());
            try {
                loader.loadClass(sample);
                fail("soft dependency class was visible to the hiding loader: " + sample);
            } catch (ClassNotFoundException expected) {
                // hidden as intended
            }
        }
    }

    @Test
    public void coreStartupClassesInitializeWithoutSoftDependencies() throws Exception {
        HidingClassLoader loader = hidingLoader();
        List<String> violations = new ArrayList<>();
        for (String name : STARTUP_CORE_CLASSES) {
            try {
                // Defining the class (superinterfaces, superclass) and initializing it both count.
                Class<?> type = Class.forName(name, true, loader);
                assertSame("core class must come from the hiding loader: " + name, loader, type.getClassLoader());
            } catch (LinkageError error) {
                // Only a missing soft-dependency type is a violation. Other init failures (for example a
                // Bukkit server that is not running in the unit test) are outside this check.
                if (causedByNoClassDefFound(error)) {
                    violations.add(name + " -> " + error);
                }
            }
        }
        assertTrue("classes that need a hidden soft dependency at init: " + violations, violations.isEmpty());
    }
}
