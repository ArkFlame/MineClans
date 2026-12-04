package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.features.AchievementRewards.Tier;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/**
 * {@code /f achievements [clan]}: the tiers a clan has reached on kills, level, claimed chunks and members, and the
 * title it has earned. Tiers are read from achievements.yml and computed from numbers the clan already has. Reading
 * the view also grants any reward tier that is newly reached, when rewards are enabled.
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
        final Faction faction;
        if (args.length == 0) {
            faction = faction(player, false);
            if (faction == null) {
                return;
            }
            stats.remember(faction);
        } else {
            faction = resolve(args[0]);
            if (faction == null) {
                send(player, "invalid-faction");
                return;
            }
            stats.remember(faction);
        }

        final AchievementRewardService rewards = plugin.getAchievementRewards();
        query(player, () -> {
            List<Tier> granted = rewards.grantDue(faction);
            Map<String, List<Tier>> tracks = rewards.configuredTracks();
            List<String> lines = AchievementReport.lines(stats, faction.getId(), thresholds(tracks),
                    rewards.titleOf(faction.getId()), this::message);
            return new Shown(lines, granted);
        }, shown -> {
            for (String line : shown.lines) {
                player.sendMessage(line);
            }
            rewards.announce(faction, shown.granted);
        });
    }

    private Faction resolve(String text) {
        Faction byName = plugin.getAPI().getFaction(text);
        if (byName != null) {
            return byName;
        }
        FactionPlayer member = plugin.getAPI().getFactionPlayer(text);
        return member == null ? null : member.getFaction();
    }

    private static Map<String, List<Integer>> thresholds(Map<String, List<Tier>> tracks) {
        Map<String, List<Integer>> out = new java.util.HashMap<>();
        for (Map.Entry<String, List<Tier>> track : tracks.entrySet()) {
            List<Integer> values = new ArrayList<>();
            for (Tier tier : track.getValue()) {
                values.add(tier.threshold);
            }
            out.put(track.getKey(), values);
        }
        return out;
    }

    private String message(String key, String... replacements) {
        return plugin.getMessages().getText("features.achievements." + key, replacements);
    }

    /** What the database lane hands back: the lines to show and the tiers granted by this view. */
    private static final class Shown {
        final List<String> lines;
        final List<Tier> granted;

        Shown(List<String> lines, List<Tier> granted) {
            this.lines = lines;
            this.granted = granted;
        }
    }
}
