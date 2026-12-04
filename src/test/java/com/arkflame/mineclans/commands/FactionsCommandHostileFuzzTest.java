package com.arkflame.mineclans.commands;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.Set;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.Test;

/**
 * Hostile-argument fuzz for {@link FactionsCommand}: every registered subcommand, every hostile token in every
 * argument position, through both {@code execute} and {@code tabComplete}, for three senders: console, a player
 * without permission and a permitted player. The test asserts only that nothing throws and that output stays
 * bounded. Sender and player are Proxy stand-ins (no Mockito, no server).
 *
 * <p>Skipped on purpose: {@code list} (it reads the whole clan table through the plugin singleton) and {@code help}
 * (paginated text that needs the live localisation service). Both have their own tests.
 */
public class FactionsCommandHostileFuzzTest {

    private static final String[] LABELS = {"f", "c"};

    /** Hostile tokens: empty, whitespace, control characters, format codes, markup, paths, numbers at the edges, long. */
    private static final String[] HOSTILE = {
        "", " ", "\t", "\u0000", "\n", "§", "%", "%amount%", "%player%", "{}", "[]", "\"", "'", "\\", "/",
        "..", "../..", "*", "?", "$", "`", "NaN", "Infinity", "-Infinity", "-0", "-1", "0", "1e400", "1e-400",
        "9999999999999999999999", "-9999999999999999999999", "0x1F", "1,000", "1.5.5", "😀", "‮",
        "玉家", "ß", "CREATE", "a b", repeat('x', 10_000), repeat('9', 400), repeat('§', 200),
    };

    private static String repeat(char c, int count) {
        StringBuilder sb = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            sb.append(c);
        }
        return sb.toString();
    }

    /** Output cap: a notice or a short usage page, never an unbounded flood of lines per call. */
    private static final int MAX_LINES_PER_CALL = 40;

    @Test
    public void everySubcommandSurvivesEveryHostileTokenForEverySender() throws Exception {
        FactionsCommand command = new FactionsCommand();
        for (String name : subcommandNames()) {
            if (name.equals("list") || name.equals("help")) {
                continue;
            }
            for (String label : LABELS) {
                for (int position = 0; position <= 2; position++) {
                    for (String token : HOSTILE) {
                        String[] args = argsWith(name, position, token);
                        for (int sender = 0; sender < 3; sender++) {
                            List<String> sink = new ArrayList<>();
                            CommandSender who = sender(sender, sink);
                            try {
                                command.execute(who, label, args);
                            } catch (RuntimeException e) {
                                throw new AssertionError("execute threw for " + name + " sender=" + sender
                                        + " position=" + position + " token=" + describe(token), e);
                            }
                            assertTrue("too much output from " + name + ": " + sink.size(),
                                    sink.size() <= MAX_LINES_PER_CALL);
                        }
                    }
                }
            }
        }
    }

    @Test
    public void tabCompletionSurvivesEveryHostileTokenForEverySender() throws Exception {
        FactionsCommand command = new FactionsCommand();
        for (String name : subcommandNames()) {
            if (name.equals("list") || name.equals("help")) {
                continue;
            }
            for (String token : HOSTILE) {
                for (int sender = 0; sender < 3; sender++) {
                    List<String> sink = new ArrayList<>();
                    CommandSender who = sender(sender, sink);
                    try {
                        List<String> offered = command.tabComplete(who, "f", new String[] {name, token});
                        assertNotNull("tab completion returned null for " + name, offered);
                        assertTrue("completion list too long for " + name, offered.size() <= 200);
                    } catch (RuntimeException e) {
                        throw new AssertionError("tabComplete threw for " + name + " sender=" + sender
                                + " token=" + describe(token), e);
                    }
                }
            }
        }
    }

    @Test
    public void hostileFirstTokenCompletionNeverThrowsForAnySender() {
        FactionsCommand command = new FactionsCommand();
        for (String token : HOSTILE) {
            for (int sender = 0; sender < 3; sender++) {
                List<String> sink = new ArrayList<>();
                assertNotNull(command.tabComplete(sender(sender, sink), "f", new String[] {token}));
                assertNotNull(command.tabComplete(sender(sender, sink), "f", new String[] {}));
            }
        }
    }

    private static String describe(String token) {
        return token.length() > 40 ? token.substring(0, 40) + "...(" + token.length() + ")" : token;
    }

    /** Puts the hostile token at {@code position} after the subcommand name; earlier slots are filled with a name. */
    private static String[] argsWith(String name, int position, String token) {
        String[] args = new String[position + 2];
        args[0] = name;
        for (int i = 1; i < args.length - 1; i++) {
            args[i] = "alpha";
        }
        args[args.length - 1] = token;
        return args;
    }

    /** 0 = console, 1 = player without permission, 2 = permitted player. */
    private static CommandSender sender(int kind, List<String> sink) {
        if (kind == 0) {
            return proxySender(false, false, sink);
        }
        return proxySender(true, kind == 2, sink);
    }

    private static CommandSender proxySender(boolean player, boolean permitted, List<String> sink) {
        Class<?>[] interfaces = player ? new Class<?>[] {Player.class} : new Class<?>[] {CommandSender.class};
        return (CommandSender) Proxy.newProxyInstance(FactionsCommandHostileFuzzTest.class.getClassLoader(),
                interfaces, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "hasPermission":
                        case "isOp":
                            return permitted;
                        case "sendMessage":
                            if (args[0] instanceof String) {
                                sink.add((String) args[0]);
                            } else if (args[0] instanceof String[]) {
                                for (String line : (String[]) args[0]) {
                                    sink.add(line);
                                }
                            }
                            return null;
                        case "getName":
                            return "tester";
                        case "getServer":
                            return emptyServer();
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        case "toString":
                            return "fuzz-sender";
                        default:
                            return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                    }
                });
    }

    /** A server with nobody online: what a real sender reports as its server when the tab list is empty. */
    private static org.bukkit.Server emptyServer() {
        return (org.bukkit.Server) Proxy.newProxyInstance(FactionsCommandHostileFuzzTest.class.getClassLoader(),
                new Class<?>[] {org.bukkit.Server.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "getOnlinePlayers":
                            return new ArrayList<Player>();
                        case "getName":
                            return "fuzz-server";
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        case "toString":
                            return "fuzz-server";
                        default:
                            return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                    }
                });
    }

    @SuppressWarnings("unchecked")
    private static Set<String> subcommandNames() throws Exception {
        Field field = FactionsCommand.class.getDeclaredField("COMMANDS");
        field.setAccessible(true);
        return new TreeSet<>(((Map<String, ?>) field.get(null)).keySet());
    }
}
