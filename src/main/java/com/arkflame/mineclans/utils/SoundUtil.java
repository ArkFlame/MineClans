package com.arkflame.mineclans.utils;

import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Predicate;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;

/** Resolves legacy and modern Bukkit sound names without linking to a version. */
public final class SoundUtil {
    private static final String[] PLING = {"BLOCK_NOTE_BLOCK_PLING", "BLOCK_NOTE_PLING", "NOTE_PLING"};
    private static final String[] CLICK = {"UI_BUTTON_CLICK", "CLICK"};
    private static final String[] LEVEL_UP = {"ENTITY_PLAYER_LEVELUP", "LEVEL_UP"};
    private static final String[] VILLAGER_NO = {"ENTITY_VILLAGER_NO", "VILLAGER_NO"};
    private static final String[] ORB = {"ENTITY_EXPERIENCE_ORB_PICKUP", "ORB_PICKUP"};
    private static final String[][] ALIAS_GROUPS = {PLING, CLICK, LEVEL_UP, VILLAGER_NO, ORB};
    private static final ConcurrentMap<String, Optional<Sound>> SOUNDS = new ConcurrentHashMap<>();
    private final Plugin plugin;
    private Cue info;
    private Cue claimEnter;
    private Cue menuClick;
    private Cue menuOpen;
    private Cue claim;
    private Cue unclaim;
    private Cue invite;
    private Cue upgradeSuccess;
    private Cue upgradeFail;
    private Cue teleportCountdown;
    private Cue kick;

    public SoundUtil(Plugin plugin) {
        this.plugin = plugin;
        reload();
    }

    /** Re-reads sounds.yml and rebuilds every cue. */
    public synchronized void reload() {
        ConfigurationSection config = new ConfigWrapper(plugin, "sounds.yml").saveDefault().load().getConfig();
        info = cue(config, "info", PLING[0]);
        claimEnter = cue(config, "claim-enter", PLING[0]);
        menuClick = cue(config, "menu-click", CLICK[0]);
        menuOpen = cue(config, "menu-open", CLICK[0]);
        claim = cue(config, "claim", LEVEL_UP[0]);
        unclaim = cue(config, "unclaim", ORB[0]);
        invite = cue(config, "invite", PLING[0]);
        upgradeSuccess = cue(config, "upgrade-success", LEVEL_UP[0]);
        upgradeFail = cue(config, "upgrade-fail", VILLAGER_NO[0]);
        teleportCountdown = cue(config, "teleport-countdown", PLING[0]);
        kick = cue(config, "kick", VILLAGER_NO[0]);
    }

    private Cue cue(ConfigurationSection config, String key, String fallback) {
        if (!config.getBoolean("enabled", true) || !config.getBoolean("sounds." + key + ".enabled", true)) {
            return null;
        }
        Cue cue = new Cue(config, "sounds." + key, fallback);
        if (cue.sound == null) {
            // Logged once per reload, never per play: the cue stays silent for this server.
            plugin.getLogger().warning("sounds.yml: unknown sound '" + config.getString("sounds." + key + ".sound", fallback)
                    + "' for '" + key + "' on this server version; that cue is silent.");
            return null;
        }
        return cue;
    }

    public void playInfo(Player player) {
        play(info, player);
    }

    public void playClaimEnter(Player player) {
        play(claimEnter, player);
    }

    public void playMenuClick(Player player) {
        play(menuClick, player);
    }

    public void playMenuOpen(Player player) {
        play(menuOpen, player);
    }

    public void playClaim(Player player) {
        play(claim, player);
    }

    public void playUnclaim(Player player) {
        play(unclaim, player);
    }

    public void playInvite(Player player) {
        play(invite, player);
    }

    public void playUpgradeSuccess(Player player) {
        play(upgradeSuccess, player);
    }

    public void playUpgradeFail(Player player) {
        play(upgradeFail, player);
    }

    public void playTeleportCountdown(Player player) {
        play(teleportCountdown, player);
    }

    public void playKick(Player player) {
        play(kick, player);
    }

    /** Plays the generic click cue, used by menus that only need feedback. */
    public void playClick(Player player) {
        playMenuClick(player);
    }

    private static void play(Cue cue, Player player) {
        if (cue != null && player != null) {
            cue.play(player);
        }
    }

    public static Sound resolve(String name) {
        if (name == null) {
            return null;
        }
        String normalized = name.trim().toUpperCase(Locale.ROOT).replace(' ', '_');
        return SOUNDS.computeIfAbsent(normalized, SoundUtil::findSound).orElse(null);
    }

    private static Optional<Sound> findSound(String name) {
        String found = resolveName(name, candidate -> soundField(candidate) != null);
        return found == null ? Optional.empty() : Optional.ofNullable(soundField(found));
    }

    /**
     * Picks the first name that the running Bukkit API knows. The requested name
     * wins when present; otherwise the alias group it belongs to is tried in
     * order. Returns {@code null} when nothing matches, and never throws.
     */
    static String resolveName(String name, Predicate<String> present) {
        if (name == null) {
            return null;
        }
        if (present.test(name)) {
            return name;
        }
        for (String[] aliases : ALIAS_GROUPS) {
            if (!contains(aliases, name)) {
                continue;
            }
            for (String candidate : aliases) {
                if (!candidate.equals(name) && present.test(candidate)) {
                    return candidate;
                }
            }
        }
        return null;
    }

    /**
     * The alias group that {@code name} belongs to, in lookup order (modern first). Empty when the name is
     * not a known alias. Exposed for tests that check every bundled default has a fallback on old servers.
     */
    static String[] aliasesOf(String name) {
        for (String[] aliases : ALIAS_GROUPS) {
            if (contains(aliases, name)) {
                return aliases.clone();
            }
        }
        return new String[0];
    }

    private static boolean contains(String[] names, String name) {
        for (String candidate : names) {
            if (candidate.equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static Sound soundField(String name) {
        // Sound is an enum on older Bukkit and a registry-backed interface on newer Bukkit.
        try {
            return (Sound) Sound.class.getField(name).get(null);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    private static final class Cue {
        private final Sound sound;
        private final float volume;
        private final float pitch;

        Cue(ConfigurationSection config, String path, String fallback) {
            sound = resolve(config.getString(path + ".sound", fallback));
            volume = setting(config.getDouble(path + ".volume", 1.0));
            pitch = setting(config.getDouble(path + ".pitch", 1.0));
        }

        private static float setting(double value) {
            float setting = (float) value;
            return Float.isFinite(setting) && setting >= 0 ? setting : 1.0F;
        }

        void play(Player player) {
            if (sound != null) {
                player.playSound(player.getLocation(), sound, volume, pitch);
            }
        }
    }
}
