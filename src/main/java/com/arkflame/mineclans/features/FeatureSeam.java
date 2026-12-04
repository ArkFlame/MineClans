package com.arkflame.mineclans.features;

import java.util.UUID;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.Faction;

/**
 * What a feature command reads from the plugin while it checks a request: the feature switch, the cached clan standing
 * of the sender, numeric settings and the reply channel. Production uses {@link PluginFeatureSeam}. Tests supply a fake,
 * so argument validation runs without a server, without the MineClans singleton and without Mockito.
 */
public interface FeatureSeam {

    /** Feature switch, read on every call so a config reload takes effect at once. */
    boolean enabled(String feature);

    /** The sender's cached clan and rank. Null when the player is not in memory. Never loads anything. */
    Standing standing(UUID playerId);

    /** A numeric setting from the feature's own config file. */
    long longSetting(String feature, String path, long fallback);

    /** A numeric setting from the feature's own config file. */
    int intSetting(String feature, String path, int fallback);

    /** Resolves {@code features.<key>} text and delivers it to the player. */
    void reply(Player player, String key, String... replacements);

    /** Clan and rank of a cached player. {@code clan} is null for a clanless player. */
    final class Standing {
        public final Faction clan;
        public final Rank rank;

        public Standing(Faction clan, Rank rank) {
            this.clan = clan;
            this.rank = rank == null ? Rank.RECRUIT : rank;
        }
    }
}
