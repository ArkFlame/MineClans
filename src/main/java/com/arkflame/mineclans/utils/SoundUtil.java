package com.arkflame.mineclans.utils;

import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;

/** Resolves legacy and modern Bukkit sound names without linking to a version. */
public final class SoundUtil {
    private static final String[] PLING = {"BLOCK_NOTE_BLOCK_PLING", "BLOCK_NOTE_PLING", "NOTE_PLING"};
    private static final ConcurrentMap<String, Optional<Sound>> SOUNDS = new ConcurrentHashMap<>();
    private final Plugin plugin;
    private Cue info;
    private Cue claimEnter;

    public SoundUtil(Plugin plugin) {
        this.plugin = plugin;
        reload();
    }

    /** Re-reads sounds.yml and rebuilds both cues. */
    public synchronized void reload() {
        ConfigurationSection config = new ConfigWrapper(plugin, "sounds.yml").saveDefault().load().getConfig();
        boolean enabled = config.getBoolean("enabled", true);
        info = enabled ? new Cue(config, "sounds.info") : null;
        claimEnter = enabled ? new Cue(config, "sounds.claim-enter") : null;
    }

    public void playInfo(Player player) {
        Cue cue = info;
        if (cue != null) {
            cue.play(player);
        }
    }

    public void playClaimEnter(Player player) {
        Cue cue = claimEnter;
        if (cue != null) {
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
        Sound exact = soundField(name);
        if (exact != null) {
            return Optional.of(exact);
        }
        for (String alias : PLING) {
            if (alias.equals(name)) {
                for (String candidate : PLING) {
                    Sound sound = candidate.equals(name) ? null : soundField(candidate);
                    if (sound != null) {
                        return Optional.of(sound);
                    }
                }
                break;
            }
        }
        return Optional.empty();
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

        Cue(ConfigurationSection config, String path) {
            sound = resolve(config.getString(path + ".sound", PLING[0]));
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
