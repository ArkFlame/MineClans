package com.arkflame.mineclans.menus;

import java.util.List;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.plugin.Plugin;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.utils.Materials;

/**
 * Reads one menu section from menus.yml. Every lookup falls back to the
 * bundled default so an older or partially edited file still renders.
 */
public final class MenuConfig {
    private final ConfigurationSection section;

    private MenuConfig(ConfigurationSection section) {
        this.section = section;
    }

    public static MenuConfig load(Plugin plugin, String menu) {
        return new MenuConfig(section(plugin, "menus." + menu));
    }

    /**
     * Reads a whole feature file, such as role-editor.yml, as one menu section. Same fallbacks as {@link #load}: the
     * live ConfigService when it exists, else the bundled file.
     */
    public static MenuConfig feature(Plugin plugin, String feature) {
        if (plugin instanceof MineClans) {
            MineClans mineClans = (MineClans) plugin;
            if (mineClans.getConfigService() != null) {
                return new MenuConfig(mineClans.getConfigService().getRoot(feature));
            }
        }
        return new MenuConfig(new ConfigWrapper(plugin, feature + ".yml").saveDefault().load().getConfig());
    }

    public static boolean globallyEnabled(Plugin plugin) {
        ConfigurationSection root = section(plugin, null);
        return root == null || root.getBoolean("enabled", true);
    }

    /** Reads through the live ConfigService when available, else the bundled file. */
    private static ConfigurationSection section(Plugin plugin, String path) {
        if (plugin instanceof MineClans) {
            MineClans mineClans = (MineClans) plugin;
            if (mineClans.getConfigService() != null) {
                ConfigurationSection root = mineClans.getConfigService().getRoot("menus");
                return path == null || root == null ? root : root.getConfigurationSection(
                        path.substring("menus.".length()));
            }
        }
        ConfigurationSection root = new ConfigWrapper(plugin, "menus.yml").saveDefault().load().getConfig();
        return path == null || root == null ? root : root.getConfigurationSection(path);
    }

    public boolean enabled(boolean fallback) {
        return section == null ? fallback : section.getBoolean("enabled", fallback);
    }

    public int rows(int fallback) {
        int rows = section == null ? fallback : section.getInt("rows", fallback);
        return rows < 1 ? fallback : Math.min(6, rows);
    }

    public int number(String path, int fallback) {
        return section == null ? fallback : section.getInt(path, fallback);
    }

    public Material material(String path, String fallback, String... legacy) {
        if (section != null) {
            List<String> names = section.getStringList(path);
            if (!names.isEmpty()) {
                return resolve(names, fallback, legacy);
            }
            String single = section.getString(path);
            if (single != null && !single.trim().isEmpty()) {
                return resolve(java.util.Collections.singletonList(single), fallback, legacy);
            }
        }
        return resolve(java.util.Collections.singletonList(fallback), fallback, legacy);
    }

    public short data(String path, short fallback) {
        if (section == null) {
            return fallback;
        }
        return (short) section.getInt(path, fallback);
    }

    private static Material resolve(List<String> names, String fallback, String... legacy) {
        for (String name : names) {
            Material material = Material.getMaterial(name.trim().toUpperCase());
            if (material != null) {
                return material;
            }
        }
        for (String name : legacy) {
            Material material = Material.getMaterial(name.toUpperCase());
            if (material != null) {
                return material;
            }
        }
        Material material = Material.getMaterial(fallback.toUpperCase());
        return material == null ? Materials.get("STAINED_GLASS_PANE") : material;
    }
}
