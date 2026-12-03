package com.arkflame.mineclans.commands;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.junit.Test;

import com.arkflame.mineclans.features.AuditLogFeature;
import com.arkflame.mineclans.services.UpgradesService;

/**
 * Command-level permission checks for {@link FactionsCommand}: every top-level subcommand is compared with
 * {@link CommandPermissions}, the nodes are checked against plugin.yml defaults, and a sender without the node
 * must receive the generic notice and never reach the handler.
 */
public class CommandPermissionTest {
    private static final String NO_PERMISSION = "factions.no-permission";
    private static final String PLUGIN_YML = "src/main/resources/plugin.yml";

    /** Staff-only subcommands and the exact node each one must be gated by. Literal on purpose. */
    private static final Map<String, String> ADMIN_ONLY = new LinkedHashMap<>();
    static {
        ADMIN_ONLY.put("delete", "mineclans.admin.delete");
        ADMIN_ONLY.put("cooldown", "mineclans.admin.cooldown");
        ADMIN_ONLY.put("god", "mineclans.god");
        ADMIN_ONLY.put("fly", "mineclans.fly");
    }

    /** Member-facing subcommands that must stay open to every player (no gate node at all). */
    private static final List<String> PLAYER_OPEN = Arrays.asList("create", "join", "leave", "home", "sethome",
            "claim", "unclaim", "claims", "map", "list", "who", "members", "power", "invite", "uninvite", "kick",
            "promote", "demote", "bank", "deposit", "withdraw", "chat", "disband", "rename", "transfer", "open",
            "invites", "announcement", "motd", "lang", "help");

    @Test
    public void adminOnlySubcommandsAreGatedByTheirAdminNode() throws Exception {
        Map<String, String> registered = registeredPermissions();
        for (Map.Entry<String, String> expected : ADMIN_ONLY.entrySet()) {
            assertEquals(expected.getKey() + " must require " + expected.getValue(),
                    expected.getValue(), registered.get(expected.getKey()));
            assertEquals(expected.getValue(), CommandPermissions.gateFor(expected.getKey()));
        }
        assertEquals(AuditLogFeature.ADMIN_PERMISSION, "mineclans.admin.audit");
        assertTrue("forced unclaim and the disbanded audit ledger need the admin node",
                CommandPermissions.OPERATOR_NODES.contains("mineclans.admin"));
        assertTrue(CommandPermissions.OPERATOR_NODES.contains(AuditLogFeature.ADMIN_PERMISSION));
    }

    @Test
    public void adminNodesDefaultToOpAndNeverToTrue() throws Exception {
        Map<String, String> defaults = pluginYmlDefaults();
        for (String node : CommandPermissions.OPERATOR_NODES) {
            assertNotNull("plugin.yml must declare " + node, defaults.get(node));
            assertEquals(node + " must default to op", "op", defaults.get(node));
        }
    }

    @Test
    public void everyGatedNodeIsDeclaredInPluginYml() throws Exception {
        Map<String, String> defaults = pluginYmlDefaults();
        for (Map.Entry<String, String> entry : registeredPermissions().entrySet()) {
            if (entry.getValue() == null) {
                continue;
            }
            assertTrue(entry.getKey() + " gated by undeclared node " + entry.getValue(),
                    defaults.containsKey(entry.getValue()));
            if (!CommandPermissions.OPERATOR_NODES.contains(entry.getValue())) {
                assertEquals("player subcommand " + entry.getKey() + " must default to true",
                        "true", defaults.get(entry.getValue()));
            }
        }
    }

    @Test
    public void registrationAndTableAgree() throws Exception {
        Map<String, String> registered = registeredPermissions();
        for (String gated : CommandPermissions.gatedSubcommands()) {
            assertTrue(gated + " is in the table but not registered", registered.containsKey(gated));
            assertEquals(gated, CommandPermissions.gateFor(gated), registered.get(gated));
        }
        for (Map.Entry<String, String> entry : registered.entrySet()) {
            assertEquals("untabled gate on " + entry.getKey(), entry.getValue(),
                    CommandPermissions.gateFor(entry.getKey()));
        }
        assertEquals(UpgradesService.PERMISSION, CommandPermissions.gateFor("upgrades"));
    }

    @Test
    public void playerSubcommandsStayOpen() throws Exception {
        Map<String, String> registered = registeredPermissions();
        for (String name : PLAYER_OPEN) {
            assertTrue(name + " must be registered", registered.containsKey(name));
            assertNull(name + " must not carry a permission gate", registered.get(name));
        }
    }

    @Test
    public void senderWithoutTheNodeGetsTheGenericNoticeAndNothingRuns() throws Exception {
        for (Map.Entry<String, String> entry : registeredPermissions().entrySet()) {
            if (entry.getValue() == null) {
                continue;
            }
            List<String> sent = new ArrayList<>();
            new FactionsCommand().execute(fakePlayer(false, sent), "f", new String[] {entry.getKey(), "x"});
            assertEquals(entry.getKey() + " must deny with the generic notice only",
                    Arrays.asList(NO_PERMISSION), sent);
        }
    }

    @Test
    public void senderWithTheNodeIsNotDeniedByTheGate() throws Exception {
        for (Map.Entry<String, String> entry : registeredPermissions().entrySet()) {
            if (entry.getValue() == null) {
                continue;
            }
            List<String> sent = new ArrayList<>();
            try {
                new FactionsCommand().execute(fakePlayer(true, sent), "f", new String[] {entry.getKey(), "x"});
            } catch (RuntimeException expectedWithoutAPlugin) {
                // The handler needs a live plugin; reaching it at all proves the gate let the sender through.
            }
            assertFalse(entry.getKey() + " denied a permitted sender", sent.contains(NO_PERMISSION));
        }
    }

    @Test
    public void genericNoPermissionKeyExistsInEveryCatalogUnderFactions() throws IOException {
        for (String catalog : new String[] {"src/main/resources/messages.yml",
                "src/main/resources/lang/en.yml", "src/main/resources/lang/es.yml"}) {
            assertTrue(catalog + " must define factions.no-permission", hasFactionsKey(catalog, "no-permission"));
        }
    }

    /** Subcommand primary name to the permission node the registered handler carries (null when open). */
    @SuppressWarnings("unchecked")
    private static Map<String, String> registeredPermissions() throws Exception {
        Field table = FactionsCommand.class.getDeclaredField("COMMANDS");
        table.setAccessible(true);
        Map<String, Object> commands = (Map<String, Object>) table.get(null);
        Map<String, String> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> entry : commands.entrySet()) {
            Object command = entry.getValue();
            Field name = command.getClass().getDeclaredField("name");
            name.setAccessible(true);
            if (!entry.getKey().equals(name.get(command))) {
                continue; // alias, not a primary name
            }
            Field permission = command.getClass().getDeclaredField("permission");
            permission.setAccessible(true);
            out.put(entry.getKey(), (String) permission.get(command));
        }
        return out;
    }

    /** Node to default value, read from the permissions block of plugin.yml. */
    private static Map<String, String> pluginYmlDefaults() throws IOException {
        Map<String, String> out = new HashMap<>();
        boolean inPermissions = false;
        String node = null;
        for (String line : Files.readAllLines(Paths.get(PLUGIN_YML), StandardCharsets.UTF_8)) {
            if (!line.startsWith(" ") && !line.trim().isEmpty()) {
                inPermissions = line.trim().equals("permissions:");
                node = null;
                continue;
            }
            if (!inPermissions) {
                continue;
            }
            if (line.startsWith("  ") && !line.startsWith("   ") && line.trim().endsWith(":")) {
                node = line.trim().substring(0, line.trim().length() - 1);
            } else if (node != null && line.trim().startsWith("default:")) {
                out.put(node, line.trim().substring("default:".length()).trim());
            }
        }
        return out;
    }

    /** True when {@code <catalog>} has {@code key} as a direct child of its top-level {@code factions:} section. */
    private static boolean hasFactionsKey(String catalog, String key) throws IOException {
        boolean inFactions = false;
        for (String line : Files.readAllLines(Paths.get(catalog), StandardCharsets.UTF_8)) {
            if (!line.startsWith(" ") && !line.trim().isEmpty()) {
                inFactions = line.trim().equals("factions:");
                continue;
            }
            if (inFactions && line.startsWith("  ") && !line.startsWith("   ") && line.trim().startsWith(key + ":")) {
                return true;
            }
        }
        return false;
    }

    /** Player proxy without any permission; records every plain-text message it receives. */
    private static Player fakePlayer(boolean permitted, List<String> sink) {
        return (Player) Proxy.newProxyInstance(CommandPermissionTest.class.getClassLoader(),
                new Class<?>[] {Player.class}, (proxy, method, args) -> {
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
                            return "permission-test-player";
                        default:
                            return method.getReturnType() == boolean.class ? Boolean.FALSE : null;
                    }
                });
    }
}
