package com.arkflame.mineclans.features;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/**
 * {@code /f achievements [clan]}: the tiers a clan has reached on kills, level, claimed chunks and members. Tiers are
 * read from achievements.yml and computed from numbers the clan already has, so nothing new is stored.
 */
public final class AchievementsFeature extends FeatureCommand {
    public static final String PERMISSION = "mineclans.achievements";

    public AchievementsFeature(MineClans plugin) {
        super(plugin, "achievements", "achievements");
    }

    @Override
    public void execute(Player player, String[] args) {
        if (!player.hasPermission(PERMISSION)) {
            send(player, "no-permission");
            return;
        }
        LiveClanStats stats = new LiveClanStats(plugin);
        final UUID clanId;
        if (args.length == 0) {
            Faction own = faction(player, false);
            if (own == null) {
                return;
            }
            stats.remember(own);
            clanId = own.getId();
        } else {
            clanId = stats.resolve(args[0]);
            if (clanId == null) {
                send(player, "invalid-faction");
                return;
            }
        }

        query(player, () -> AchievementReport.lines(stats, clanId, configuredTiers(), this::message), lines -> {
            for (String line : lines) {
                player.sendMessage(line);
            }
        });
    }

    /** Cleaned tier lists per track from achievements.yml. A track that is missing or not a list gets no entry. */
    private Map<String, List<Integer>> configuredTiers() {
        Map<String, List<Integer>> tiers = new HashMap<>();
        for (String track : AchievementReport.TRACKS) {
            Object raw = plugin.getConfigService().get(feature, track);
            if (raw instanceof List) {
                tiers.put(track, ClanAchievementRules.parse((List<?>) raw));
            }
        }
        return tiers;
    }

    private String message(String key, String... replacements) {
        return plugin.getMessages().getText("features.achievements." + key, replacements);
    }
}
