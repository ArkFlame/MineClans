package com.arkflame.mineclans.modernlib.commands;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.Plugin;

public abstract class ModernCommand extends Command implements CommandExecutor, TabCompleter {
    public ModernCommand(String name) {
        super(name);
    }

    public ModernCommand(String name, String ...aliases) {
        super(name);
        setAliases(Arrays.asList(aliases));
    }

    public void register(Plugin plugin) {
        PluginCommand command = plugin.getServer().getPluginCommand(plugin.getName().toLowerCase(Locale.ROOT) + ":" + getName());
        if (command == null) {
            command = plugin.getServer().getPluginCommand(getName());
        }
        if (command == null || command.getPlugin() != plugin) {
            throw new IllegalStateException("Missing command in plugin.yml: " + getName());
        }
        command.setExecutor(this);
        command.setTabCompleter(this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        return execute(sender, label, args);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return tabComplete(sender, alias, args);
    }

    @Override
    public boolean execute(CommandSender sender, String label, String[] args) {
        onCommand(sender, new ModernArguments(label, dropBlankTokens(args)));
        return true;
    }

    /**
     * Bukkit splits the raw command line on single spaces, so "/f  create x"
     * arrives as ["", "create", "x"]. Blank tokens are removed here so the
     * subcommand name is always the first real token.
     */
    protected static String[] dropBlankTokens(String[] args) {
        if (args == null) {
            return new String[0];
        }
        List<String> kept = new ArrayList<>(args.length);
        for (String arg : args) {
            if (arg != null && !arg.trim().isEmpty()) {
                kept.add(arg);
            }
        }
        return kept.toArray(new String[0]);
    }

    // Implement this method in your own class to define logic
    public abstract void onCommand(CommandSender sender, ModernArguments args);
}
