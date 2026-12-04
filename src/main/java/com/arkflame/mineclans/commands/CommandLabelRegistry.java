package com.arkflame.mineclans.commands;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/**
 * Removes command labels from the server's command map at startup, so typing a disabled label says "Unknown command"
 * and clients stop suggesting it. Uses reflection on {@code SimpleCommandMap#knownCommands}, which exists on Bukkit,
 * Spigot, Paper and Folia from 1.8 on. Only entries that point at this plugin's command are removed, so another
 * plugin's label is never touched. Failures are logged and leave the labels registered.
 */
public final class CommandLabelRegistry {
    private CommandLabelRegistry() {
    }

    /** Removes {@code labels} that point at {@code plugin}'s commands. Returns the number of entries removed. */
    public static int remove(Plugin plugin, Collection<String> labels) {
        if (labels == null || labels.isEmpty()) {
            return 0;
        }
        Map<String, Command> known = knownCommands();
        if (known == null) {
            plugin.getLogger().warning("commands.yml: could not read the command map, so no label was removed");
            return 0;
        }
        int removed = 0;
        String prefix = plugin.getName().toLowerCase(Locale.ROOT) + ":";
        for (String label : labels) {
            String word = label.toLowerCase(Locale.ROOT);
            for (String key : new String[] {word, prefix + word}) {
                Command command = known.get(key);
                if (command instanceof PluginCommand && ((PluginCommand) command).getPlugin() == plugin) {
                    known.remove(key);
                    removed++;
                }
            }
        }
        refreshClients();
        return removed;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Command> knownCommands() {
        try {
            Object commandMap = commandMap();
            if (commandMap == null) {
                return null;
            }
            Field field = findField(commandMap.getClass(), "knownCommands");
            if (field == null) {
                return null;
            }
            field.setAccessible(true);
            return (Map<String, Command>) field.get(commandMap);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static Object commandMap() throws ReflectiveOperationException {
        Object server = Bukkit.getServer();
        try {
            Method method = server.getClass().getMethod("getCommandMap");
            return method.invoke(server);
        } catch (NoSuchMethodException e) {
            Field field = findField(server.getClass(), "commandMap");
            if (field == null) {
                return null;
            }
            field.setAccessible(true);
            return field.get(server);
        }
    }

    private static Field findField(Class<?> type, String name) {
        for (Class<?> c = type; c != null; c = c.getSuperclass()) {
            try {
                return c.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                // keep walking up the hierarchy
            }
        }
        return null;
    }

    /** Sends the command tree to each online player (Player#updateCommands, 1.13 and later). Older servers skip it. */
    private static void refreshClients() {
        try {
            Method update = Player.class.getMethod("updateCommands");
            for (Player player : Bukkit.getOnlinePlayers()) {
                update.invoke(player);
            }
        } catch (NoSuchMethodException ignored) {
            // Before 1.13 the client keeps old suggestions until it reconnects.
        } catch (ReflectiveOperationException | RuntimeException e) {
            Bukkit.getLogger().log(Level.FINE, "updateCommands failed", e);
        }
    }
}
