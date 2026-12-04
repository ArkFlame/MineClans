package com.arkflame.mineclans.commands;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;

import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.Test;

/**
 * Table-driven tab completion for every registered /f name, primary and alias alike. For argument counts 0 to 4 it
 * covers a blank, unknown, upper-case, null and special-character token, from a player and from the console. No row
 * may throw, return null, or return a null entry.
 */
public class FactionsTabCompleteTableTest {

    /** Words typed after the subcommand: blank, plain, numeric, spaced, colour-coded, hex-coded, null. */
    private static final String[] FILLERS = {"", "x", "9", "a b", "&c", "&#ff00ff", null};

    @Test
    public void everyRegisteredNameCompletesWithoutThrowingForArgCountsZeroToFour() throws Exception {
        TreeSet<String> names = registeredNames();
        assertTrue("registry must not be empty", names.size() > 40);
        FactionsCommand command = new FactionsCommand();
        List<CommandSender> senders = Arrays.asList(player(), console());
        for (CommandSender sender : senders) {
            for (String name : names) {
                for (String[] row : rowsFor(name)) {
                    String shown = sender.getClass().getSimpleName() + " " + Arrays.toString(row);
                    List<String> suggestions;
                    try {
                        suggestions = command.tabComplete(sender, "f", row);
                    } catch (RuntimeException e) {
                        fail("tabComplete threw for " + shown + ": " + e);
                        return;
                    }
                    assertNotNull("null suggestions for " + shown, suggestions);
                    for (String suggestion : suggestions) {
                        assertNotNull("null suggestion for " + shown, suggestion);
                    }
                }
            }
        }
    }

    /** Argument arrays for one first word: zero words, then the word with every filler in each later position. */
    static List<String[]> rowsFor(String name) {
        List<String[]> rows = new ArrayList<>();
        rows.add(new String[0]);
        String[] firsts = {name, name.toUpperCase(), "", null, "unknown-" + name};
        for (String first : firsts) {
            rows.add(new String[] {first});
        }
        for (int count = 2; count <= 4; count++) {
            for (String filler : FILLERS) {
                String[] row = new String[count];
                row[0] = name;
                for (int i = 1; i < count; i++) {
                    row[i] = filler;
                }
                rows.add(row);
            }
        }
        return rows;
    }

    /** Every key of the subcommand registry, aliases included. */
    @SuppressWarnings("unchecked")
    private static TreeSet<String> registeredNames() throws Exception {
        Field registry = FactionsCommand.class.getDeclaredField("COMMANDS");
        registry.setAccessible(true);
        TreeSet<String> names = new TreeSet<>();
        for (String key : ((Map<String, ?>) registry.get(null)).keySet()) {
            names.add(key);
        }
        return names;
    }

    private static Server server() {
        return (Server) Proxy.newProxyInstance(Server.class.getClassLoader(), new Class<?>[] {Server.class},
                (proxy, method, args) -> "getOnlinePlayers".equals(method.getName())
                        ? Collections.emptyList() : defaultValue(method.getReturnType()));
    }

    private static Player player() {
        Server server = server();
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[] {Player.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "hasPermission":
                        case "isOp":
                            return true;
                        case "getServer":
                            return server;
                        case "getUniqueId":
                            return UUID.fromString("00000000-0000-0000-0000-0000000000aa");
                        case "getName":
                            return "Tester";
                        case "toString":
                            return "Tester";
                        default:
                            return defaultValue(method.getReturnType());
                    }
                });
    }

    private static CommandSender console() {
        Server server = server();
        return (CommandSender) Proxy.newProxyInstance(CommandSender.class.getClassLoader(),
                new Class<?>[] {CommandSender.class},
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "hasPermission":
                            return true;
                        case "getServer":
                            return server;
                        case "getName":
                            return "CONSOLE";
                        default:
                            return defaultValue(method.getReturnType());
                    }
                });
    }

    private static Object defaultValue(Class<?> type) {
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
}
