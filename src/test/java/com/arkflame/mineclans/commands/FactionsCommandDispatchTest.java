package com.arkflame.mineclans.commands;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.Test;

import com.arkflame.mineclans.modernlib.commands.ModernArguments;

/**
 * Table-driven dispatch and tab-completion checks for {@link FactionsCommand}.
 * Runs without a live plugin instance: every path that needs MineClans state
 * is either guarded to a null-safe fallback or excluded and noted below.
 */
public class FactionsCommandDispatchTest {
    private static final String NO_CONSOLE = "factions.no-console";
    private static final String[] LABELS = {"mineclans", "f", "c", "clans", "clan", "guilds", "guild", "factions"};
    /** Argument shapes: none, one, many. */
    private static final String[][] SHAPES = {{}, {"x"}, {"alpha", "beta", "gamma"}};
    /** Unusual tokens: blank, unicode, non-breaking space, mixed case. */
    private static final String[] ODD_TOKENS = {"", "   ", "玉家", "a b", "CREATE", "ß"};

    @Test
    public void everyRegisteredSubcommandAndAliasDispatchesWithAnyArity() throws Exception {
        FactionsCommand command = new FactionsCommand();
        for (String name : registeredNames()) {
            // "help" renders paginated text that needs the live localisation service;
            // it is covered by helpUsagesListEveryVisibleSubcommand instead.
            if (name.equals("help")) continue;
            for (String label : LABELS) {
                for (String[] shape : SHAPES) {
                    List<String> console = new ArrayList<>();
                    command.execute(fakeSender(false, false, console), label, withName(name, shape));
                    assertEquals("console must always get the no-console message: " + name,
                            Arrays.asList(NO_CONSOLE), console);
                    for (String odd : ODD_TOKENS) {
                        List<String> sent = new ArrayList<>();
                        command.execute(fakeSender(true, true, sent), label, withName(name, odd));
                        assertTrue("unexpected output for " + name + " with odd token", sent.size() <= 1);
                    }
                    List<String> player = new ArrayList<>();
                    command.execute(fakeSender(true, true, player), label, withName(name, shape));
                    assertTrue("player output must be empty or a single notice: " + name, player.size() <= 1);
                }
            }
        }
    }

    @Test
    public void unpermittedPlayerGetsNoticeOrNothingNeverAnException() throws Exception {
        FactionsCommand command = new FactionsCommand();
        Set<String> notices = new HashSet<>(Arrays.asList("factions.no-permission", "features.disabled"));
        for (String name : registeredNames()) {
            if (name.equals("help")) continue;
            List<String> sent = new ArrayList<>();
            command.execute(fakeSender(true, false, sent), "c", new String[] {name, "x"});
            for (String message : sent) {
                assertTrue(name + " leaked: " + message, notices.contains(message));
            }
        }
    }

    @Test
    public void labelNeverChangesWhatIsDispatched() throws Exception {
        // Regression for the original /c bug: the label must not become a subcommand.
        AtomicReference<ModernArguments> seen = new AtomicReference<>();
        FactionsCommand capturing = new FactionsCommand() {
            @Override
            public void onCommand(CommandSender sender, ModernArguments args) {
                seen.set(args);
            }
        };
        for (String label : LABELS) {
            capturing.execute(fakeSender(true, true, new ArrayList<>()), label, new String[] {"create", "Alpha"});
            assertEquals(label, seen.get().getLabel());
            assertArrayEquals(new String[] {"create", "Alpha"}, seen.get().getArgs());
        }
    }

    /** {@code /c hello world} is clan chat: the text is sent through Player.chat with the exact words. */
    @Test
    public void cAliasWithTextSendsChatWithExactText() {
        FactionsCommand command = new FactionsCommand();
        List<String> chats = new ArrayList<>();
        command.execute(chattingPlayer(chats), "c", new String[] {"hello", "world"});
        assertEquals(Arrays.asList("hello world"), chats);

        chats.clear();
        command.execute(chattingPlayer(chats), "C", new String[] {"Hi!", "ßé", "玉家"});
        assertEquals(Arrays.asList("Hi! ßé 玉家"), chats);
    }

    /**
     * Subcommands that are not on the /c allow-list are chat text after {@code /c}, even when they are real
     * subcommands: "/c create Alpha" says "create Alpha" to the clan. {@code /f} never chats.
     */
    @Test
    public void nonAllowListedSubcommandsAfterCAreChatAndFAliasNeverChats() {
        FactionsCommand command = new FactionsCommand();
        List<String> chats = new ArrayList<>();
        command.execute(chattingPlayer(chats), "c", new String[] {"create", "Alpha"});
        command.execute(chattingPlayer(chats), "c", new String[] {"CREATE", "Alpha"});
        assertEquals(Arrays.asList("create Alpha", "CREATE Alpha"), chats);

        chats.clear();
        command.execute(chattingPlayer(chats), "f", new String[] {"create", "Alpha"});
        assertTrue("/f must never chat: " + chats, chats.isEmpty());
    }

    /** Destructive words after {@code /c} are chat: "/c leave now" does not leave the clan. */
    @Test
    public void destructiveWordsAfterCAreChatNotCommands() {
        FactionsCommand command = new FactionsCommand();
        List<String> chats = new ArrayList<>();
        for (String word : new String[] {"leave", "disband", "kick", "ban", "claim", "unclaim", "transfer"}) {
            command.execute(chattingPlayer(chats), "c", new String[] {word, "now"});
        }
        assertEquals(Arrays.asList("leave now", "disband now", "kick now", "ban now", "claim now", "unclaim now",
                "transfer now"), chats);
    }

    /** Allow-listed words typed alone run the command and are not chatted. */
    @Test
    public void allowListedWordsAloneAfterCDispatchNotChat() {
        FactionsCommand command = new FactionsCommand();
        List<String> chats = new ArrayList<>();
        // "top", "seen" and "map" are features, which only exist with a running plugin, so they are not used here.
        for (String word : new String[] {"who", "info", "list", "motd"}) {
            command.execute(chattingPlayer(chats), "c", new String[] {word});
        }
        assertTrue("allow-listed words must not be chatted: " + chats, chats.isEmpty());
    }

    /** Every alias that plugin.yml declares must be the same set the executor registers, so none routes differently. */
    @Test
    public void pluginYmlAliasesMatchTheExecutorAliases() throws Exception {
        java.nio.file.Path yml = java.nio.file.Paths.get("src/main/resources/plugin.yml");
        String declared = null;
        for (String line : java.nio.file.Files.readAllLines(yml, java.nio.charset.StandardCharsets.UTF_8)) {
            if (line.trim().startsWith("aliases:")) {
                declared = line.substring(line.indexOf('[') + 1, line.indexOf(']'));
            }
        }
        assertNotNull("plugin.yml must declare aliases for mineclans", declared);
        Set<String> fromYml = new TreeSet<>();
        for (String alias : declared.split(",")) {
            fromYml.add(alias.trim());
        }
        Set<String> expected = new TreeSet<>(Arrays.asList(LABELS));
        expected.remove("mineclans");
        assertEquals(expected, fromYml);
        assertTrue(new TreeSet<>(Arrays.asList(LABELS)).containsAll(fromYml));
    }

    /**
     * Routing matrix for the original /c bug: /c with words chats unless the first word is a subcommand or feature;
     * /c with no words and every /f label never chat, so they take the same dispatch path as /f.
     */
    @Test
    public void cRoutingMatrixMatchesFAliasExceptForChatWords() {
        for (String label : LABELS) {
            for (boolean knownFirst : new boolean[] {false, true}) {
                assertFalse("no words never chats: " + label,
                        FactionsCommand.routesToChat(label, false, knownFirst));
            }
            assertFalse("/f never chats: " + label,
                    label.equalsIgnoreCase("f") && FactionsCommand.routesToChat(label, true, false));
        }
        assertTrue(FactionsCommand.routesToChat("c", true, false));
        assertTrue(FactionsCommand.routesToChat("C", true, false));
        assertFalse("/c trust is the trust feature, not chat", FactionsCommand.routesToChat("c", true, true));
        assertFalse(FactionsCommand.routesToChat("c", false, false));
    }

    /**
     * {@code /c <word> x} for a registered subcommand that is not on the allow-list is chat. Before the allow-list
     * this dispatched; the change is deliberate so {@code /c claim}, {@code /c disband} and {@code /c trusted} say the
     * words in clan chat.
     */
    @Test
    public void cAliasWithRegisteredSubcommandNotOnTheAllowListChats() {
        FactionsCommand command = new FactionsCommand();
        List<String> chats = new ArrayList<>();
        for (String word : new String[] {"claim", "disband", "trusted"}) {
            command.execute(chattingPlayer(chats), "c", new String[] {word, "x"});
        }
        assertEquals(Arrays.asList("claim x", "disband x", "trusted x"), chats);
    }

    /** Tab completion after {@code /c} offers only allow-listed words, so it never suggests a word that would chat. */
    @Test
    public void cAliasTabCompletionOffersOnlyAllowListedWords() {
        FactionsCommand command = new FactionsCommand();
        List<String> offered = command.tabComplete(fakePlayer(true), "c", new String[] {""});
        assertTrue("allow-listed words are offered: " + offered, offered.containsAll(Arrays.asList("who", "info", "help")));
        for (String word : new String[] {"leave", "disband", "kick", "claim", "transfer"}) {
            assertFalse("/c must not suggest " + word + ": " + offered, offered.contains(word));
        }
        assertEquals("nothing is offered once the first word is chat", Arrays.asList(),
                command.tabComplete(fakePlayer(true), "c", new String[] {"leave", ""}));
        assertTrue("/f keeps the full list", command.tabComplete(fakePlayer(true), "f", new String[] {""})
                .contains("leave"));
    }

    @Test
    public void chatAliasRecognisesOnlyTheShortLabel() {
        assertTrue(FactionsCommand.isChatAlias("c"));
        assertTrue(FactionsCommand.isChatAlias("C"));
        for (String label : new String[] {"f", "clan", "clans", "guild", "factions", "mineclans"}) {
            assertFalse(label, FactionsCommand.isChatAlias(label));
        }
    }

    @Test
    public void blankAndUnicodeTokensAreNormalisedBeforeDispatch() {
        AtomicReference<ModernArguments> seen = new AtomicReference<>();
        FactionsCommand capturing = new FactionsCommand() {
            @Override
            public void onCommand(CommandSender sender, ModernArguments args) {
                seen.set(args);
            }
        };
        capturing.execute(fakeSender(true, true, new ArrayList<>()), "f",
                new String[] {"", "  ", "create", "玉家"});
        assertArrayEquals(new String[] {"create", "玉家"}, seen.get().getArgs());
        capturing.execute(fakeSender(true, true, new ArrayList<>()), "f", null);
        assertEquals(0, seen.get().getArgs().length);
    }

    @Test
    public void unknownSubcommandIsNotAnExceptionForConsole() {
        List<String> console = new ArrayList<>();
        new FactionsCommand().execute(fakeSender(false, true, console), "f", new String[] {"nonsense-xyz"});
        assertEquals(Arrays.asList(NO_CONSOLE), console);
    }

    @Test
    public void tabCompletesEveryRegisteredNameByPrefix() throws Exception {
        FactionsCommand command = new FactionsCommand();
        Player player = fakePlayer(true);
        for (String name : registeredNames()) {
            List<String> suggestions = command.tabComplete(player, "f", new String[] {name});
            if (name.equals("upgrades")) {
                // Upgrades is gated on its service, which needs the live plugin.
                assertFalse("upgrades must be filtered when the service is unavailable",
                        suggestions.contains(name));
            } else {
                assertTrue("missing completion for " + name + " in " + suggestions, suggestions.contains(name));
            }
        }
        assertTrue(command.tabComplete(player, "f", new String[] {"CRE"}).contains("create"));
        assertTrue(command.tabComplete(player, "f", new String[] {"玉"}).isEmpty());
    }

    @Test
    public void tabCompletionIsPermissionFiltered() throws Exception {
        FactionsCommand command = new FactionsCommand();
        List<String> open = command.tabComplete(fakePlayer(false), "f", new String[] {""});
        for (String gated : Arrays.asList("god", "fly", "delete", "cooldown", "reload")) {
            assertFalse(gated + " must not be offered without permission", open.contains(gated));
        }
        assertTrue(open.contains("list"));
        assertTrue(command.tabComplete(fakePlayer(false), "f", new String[] {"events", ""}).isEmpty());
        assertEquals(Arrays.asList("end", "start"),
                command.tabComplete(fakePlayer(true), "f", new String[] {"events", ""}));
    }

    @Test
    public void chatChannelsAreCompleted() {
        List<String> channels = new FactionsCommand().tabComplete(fakePlayer(true), "f", new String[] {"chat", ""});
        assertEquals(new TreeSet<>(Arrays.asList("a", "f", "public", "t")), new TreeSet<>(channels));
    }

    @Test
    public void pageNumbersAreCompletedForPagedCommands() {
        FactionsCommand command = new FactionsCommand();
        for (String paged : Arrays.asList("list", "claims", "help", "audit")) {
            List<String> pages = command.tabComplete(fakePlayer(true), "f", new String[] {paged, ""});
            for (int page = 1; page <= 5; page++) {
                assertTrue(paged + " must offer page " + page, pages.contains(String.valueOf(page)));
            }
        }
        assertTrue(command.tabComplete(fakePlayer(true), "f", new String[] {"audit", ""}).contains("disbanded"));
    }

    @Test
    public void extraArgumentsCompleteToNothingAndDoNotThrow() {
        FactionsCommand command = new FactionsCommand();
        assertTrue(command.tabComplete(fakePlayer(true), "f", new String[] {"create", "a", "b"}).isEmpty());
    }

    @Test
    public void consoleOnlyGetsHelpInCompletion() {
        List<String> console = new FactionsCommand().tabComplete(fakeSender(false, false, new ArrayList<>()), "f",
                new String[] {""});
        assertEquals(Arrays.asList("help"), console);
    }

    @Test
    public void helpUsagesListEveryVisibleSubcommand() throws Exception {
        Map<String, String> usages = FactionsCommand.helpUsages(fakePlayer(true));
        assertEquals("/f create <name>", usages.get("create"));
        assertEquals("/f chat [f|a|t|public]", usages.get("chat"));
        assertNotNull(usages.get("help"));
        assertTrue("a fully permitted player sees god", usages.containsKey("god"));
        assertFalse("god needs mineclans.god and must be hidden", FactionsCommand.helpUsages(fakePlayer(false)).containsKey("god"));
        for (String key : usages.keySet()) {
            assertTrue("usage must start with /f: " + key, usages.get(key).startsWith("/f "));
        }
    }

    private static String[] withName(String name, String... rest) {
        String[] out = new String[rest.length + 1];
        out[0] = name;
        System.arraycopy(rest, 0, out, 1, rest.length);
        return out;
    }

    @SuppressWarnings("unchecked")
    private static Set<String> registeredNames() throws Exception {
        Field field = FactionsCommand.class.getDeclaredField("COMMANDS");
        field.setAccessible(true);
        return new TreeSet<>(((Map<String, ?>) field.get(null)).keySet());
    }

    private static Player fakePlayer(boolean permitted) {
        return (Player) fakeSender(true, permitted, new ArrayList<>());
    }

    /** Permitted player proxy that records every {@code chat(String)} call. */
    private static Player chattingPlayer(List<String> chats) {
        return (Player) Proxy.newProxyInstance(FactionsCommandDispatchTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "chat":
                            chats.add((String) args[0]);
                            return null;
                        case "hasPermission":
                        case "isOp":
                            return Boolean.TRUE;
                        case "getName":
                            return "tester";
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        case "toString":
                            return "chatting-player";
                        default:
                            return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                    }
                });
    }

    /** Proxy sender: records plain-text messages and answers permission checks with a fixed value. */
    private static CommandSender fakeSender(boolean player, boolean permitted, List<String> sink) {
        Class<?>[] interfaces = player ? new Class<?>[] {Player.class} : new Class<?>[] {CommandSender.class};
        return (CommandSender) Proxy.newProxyInstance(FactionsCommandDispatchTest.class.getClassLoader(), interfaces,
                (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "hasPermission":
                        case "isOp":
                            return permitted;
                        case "sendMessage":
                            if (args[0] instanceof String) sink.add((String) args[0]);
                            return null;
                        case "getName":
                            return "tester";
                        case "hashCode":
                            return System.identityHashCode(proxy);
                        case "equals":
                            return proxy == args[0];
                        case "toString":
                            return "fake-sender";
                        default:
                            return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                    }
                });
    }
}
