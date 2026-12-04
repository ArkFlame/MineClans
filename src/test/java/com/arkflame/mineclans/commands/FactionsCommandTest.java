package com.arkflame.mineclans.commands;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.io.InputStreamReader;
import java.lang.reflect.Constructor;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.SimpleCommandMap;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.Test;

import com.arkflame.mineclans.modernlib.commands.ModernArguments;

public class FactionsCommandTest {
    @Test
    public void registeringAgainRebindsTheSameDescriptorCommand() throws Exception {
        AtomicReference<SimpleCommandMap> commands = new AtomicReference<>();
        Server server = (Server) Proxy.newProxyInstance(Server.class.getClassLoader(), new Class<?>[] {Server.class},
                (proxy, method, args) -> "getPluginCommand".equals(method.getName())
                        ? commands.get().getCommand((String) args[0]) : null);
        commands.set(new SimpleCommandMap(server));
        Plugin plugin = (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[] {Plugin.class},
                (proxy, method, args) -> {
                    if ("getServer".equals(method.getName())) return server;
                    if ("getName".equals(method.getName())) return "MineClans";
                    if ("getLogger".equals(method.getName())) return Logger.getAnonymousLogger();
                    if ("isEnabled".equals(method.getName())) return true;
                    throw new UnsupportedOperationException(method.getName());
                });
        Constructor<PluginCommand> constructor = PluginCommand.class.getDeclaredConstructor(String.class, Plugin.class);
        constructor.setAccessible(true);
        PluginCommand descriptor = constructor.newInstance("mineclans", plugin);
        FactionsCommand first = new FactionsCommand();
        descriptor.setAliases(first.getAliases());
        commands.get().register("mineclans", descriptor);
        first.register(plugin);
        assertSame(first, descriptor.getTabCompleter());
        AtomicReference<String> executedAs = new AtomicReference<>();
        FactionsCommand second = new FactionsCommand() {
            @Override
            public void onCommand(CommandSender sender, ModernArguments args) {
                executedAs.set(args.getLabel());
            }
        };
        second.register(plugin);
        assertSame(second, descriptor.getTabCompleter());
        for (String alias : first.getAliases()) {
            assertSame(descriptor, commands.get().getCommand(alias));
            assertSame(descriptor, commands.get().getCommand("mineclans:" + alias));
            assertTrue(commands.get().getCommand(alias).execute(sender(CommandSender.class, ""), alias, new String[0]));
            assertEquals(alias, executedAs.get());
        }
    }

    @Test
    public void completionFiltersCommandsByPrefixSenderAndPermission() {
        FactionsCommand command = new FactionsCommand();
        Player player = sender(Player.class, "mineclans.fly");
        assertEquals(Arrays.asList("ff", "fly", "focus", "friendlyfire"),
                command.tabComplete(player, "f", new String[] {"F"}));
        assertFalse(command.tabComplete(player, "f", new String[] {"de"}).contains("delete"));
        List<String> console = command.tabComplete(sender(CommandSender.class, ""), "f", new String[] {""});
        assertEquals(Collections.singletonList("help"), console);
    }

    @Test
    public void eventActionsRequireTheirOwnPermissionsAndMatchPrefix() {
        FactionsCommand command = new FactionsCommand();
        Player player = sender(Player.class, "mineclans.events.end");
        assertEquals(Collections.singletonList("end"),
                command.tabComplete(player, "f", new String[] {"EVENT", "E"}));
        assertTrue(command.tabComplete(player, "f", new String[] {"events", "s"}).isEmpty());
        assertTrue(command.tabComplete(player, "f", new String[] {"events", "end", ""}).isEmpty());
    }

    @Test
    public void helpListsEveryRegisteredSubcommand() {
        Map<String, String> usages = FactionsCommand.helpUsages(sender(Player.class, ""));
        for (String name : new String[] {"help", "create", "join", "leave", "claim", "unclaim", "claims",
                "who", "bank", "deposit", "withdraw", "chest", "events", "list", "transfer", "lang"}) {
            assertTrue(name, usages.containsKey(name));
        }
    }

    private static <T extends CommandSender> T sender(Class<T> type, String permission) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (proxy, method, args) -> {
                    if ("hasPermission".equals(method.getName())) return permission.equals(args[0]);
                    throw new UnsupportedOperationException(method.getName());
                }));
    }

    @Test
    public void declaredAliasesMatchCodeAliases() throws Exception {
        try (InputStreamReader descriptor = new InputStreamReader(
                getClass().getResourceAsStream("/plugin.yml"), StandardCharsets.UTF_8)) {
            YamlConfiguration config = YamlConfiguration.loadConfiguration(descriptor);
            FactionsCommand command = new FactionsCommand();
            assertEquals("mineclans", command.getName());
            assertTrue(config.getConfigurationSection("commands").getKeys(false).contains(command.getName()));
            assertEquals(config.getStringList("commands." + command.getName() + ".aliases"), command.getAliases());
        }
    }
}
