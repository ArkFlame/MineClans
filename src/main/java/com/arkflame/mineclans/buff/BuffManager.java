package com.arkflame.mineclans.buff;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.menus.BuffsMenu;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;

public class BuffManager {
    private Map<String, Buff> buffs = new HashMap<>();
    private Collection<ActiveBuff> activeBuffs = ConcurrentHashMap.newKeySet();
    private ConfigWrapper config;

    public BuffManager(ConfigWrapper config) {
        this.config = config;
        loadBuffs();
    }

    public void reload() {
        loadBuffs();
    }

    /** Swaps in a freshly loaded configuration and rebuilds the shop. */
    public void reload(ConfigWrapper config) {
        if (config != null) {
            this.config = config;
        }
        loadBuffs();
    }

    private void loadBuffs() {
        buffs.clear();
        // Buffs are off (empty config) or the section was removed: start with an empty shop.
        if (config == null || !config.contains("buffs.custom-buffs")) {
            return;
        }
        ConfigurationSection section = config.getConfigurationSection("buffs.custom-buffs");
        if (section == null) {
            return;
        }
        for (String buffName : section.getKeys(false)) {
            String path = "buffs.custom-buffs." + buffName;

            String displayName = config.getString(path + ".display_name");
            List<String> lore = config.getStringList(path + ".lore");
            double price = config.getDouble(path + ".price");
            int slot = config.getInt(path + ".slot");

            List<BuffEffect> effects = new ArrayList<>();
            for (String effectStr : config.getStringList(path + ".effects")) {
                BuffEffect effect = parseEffect(effectStr);
                if (effect == null) {
                    warn("Skipping invalid buff effect '" + effectStr + "' in buff " + buffName);
                    continue;
                }
                effects.add(effect);
            }
            String material = config.getString(path + ".material");

            Buff buff = new Buff(buffName, displayName, lore, effects, price, slot, material);
            buffs.put(buffName, buff);
        }
    }

    /** Parses "EFFECT,amplifier,duration". Returns null for anything malformed or unknown; never throws. */
    static BuffEffect parseEffect(String effectStr) {
        if (effectStr == null) {
            return null;
        }
        String[] parts = effectStr.split(",");
        if (parts.length < 3) {
            return null;
        }
        PotionEffectType type = PotionEffectType.getByName(parts[0].trim());
        if (type == null) {
            return null;
        }
        try {
            int amplifier = Integer.parseInt(parts[1].trim());
            int duration = Integer.parseInt(parts[2].trim());
            return new BuffEffect(type, amplifier, duration);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static void warn(String message) {
        MineClans plugin = MineClans.getInstance();
        if (plugin != null) {
            plugin.getLogger().warning(message);
        }
    }

    public Buff getBuff(String name) {
        return buffs.get(name);
    }

    public Map<String, Buff> getBuffs() {
        return buffs;
    }

    public void openBuffMenu(Player player, Faction faction) {
        // Built per viewer so the title and item text follow that player's language.
        new BuffsMenu(player, buffs.values()).openInventory(player);
    }

    public Collection<ActiveBuff> getActiveBuffs() {
        return activeBuffs;
    }
}
