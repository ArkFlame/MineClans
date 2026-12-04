package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.List;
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

    /** Config key and message label for each track, in the order they print. */
    private static final String[] TRACKS = {"kills", "level", "claims", "members"};

    public AchievementsFeature(MineClans plugin) {
        super(plugin, "achievements", "achievements");
    }

    @Override
    public void execute(Player player, String[] args) {
        if (!player.hasPermission(PERMISSION)) {
            send(player, "no-permission");
            return;
        }
        Faction target;
        if (args.length == 0) {
            target = faction(player, false);
            if (target == null) {
                return;
            }
        } else {
            target = resolve(args[0]);
            if (target == null) {
                send(player, "invalid-faction");
                return;
            }
        }

        final Faction faction = target;
        query(player, () -> lines(faction), lines -> {
            for (String line : lines) {
                player.sendMessage(line);
            }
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

    /** Runs on the database executor: member kills and the claim count. */
    private List<String> lines(Faction faction) {
        int kills = 0;
        List<UUID> members = new ArrayList<>(faction.getMembers());
        for (UUID memberId : members) {
            FactionPlayer member = plugin.getAPI().getFactionPlayer(memberId);
            if (member != null) {
                kills += member.getKills();
            }
        }
        int claims = plugin.getClaimedChunks().getClaimedChunkCount(faction.getId());
        int level = plugin.getClanLevelService().level(faction);

        long[] values = {kills, level, claims, members.size()};
        List<String> lines = new ArrayList<>();
        lines.add(message("header", "%faction%", faction.getDisplayName()));
        for (int i = 0; i < TRACKS.length; i++) {
            List<Integer> tiers = ClanAchievementRules.parse(configuredTiers(TRACKS[i]));
            if (tiers.isEmpty()) {
                continue;
            }
            lines.add(trackLine(TRACKS[i], values[i], tiers));
        }
        return lines;
    }

    private String trackLine(String track, long value, List<Integer> tiers) {
        String label = message("track-" + track);
        List<Integer> earned = ClanAchievementRules.earned(value, tiers);
        int next = ClanAchievementRules.next(value, tiers);
        if (next == -1) {
            return message("max", "%track%", label, "%value%", Long.toString(value));
        }
        if (earned.isEmpty()) {
            return message("none", "%track%", label, "%value%", Long.toString(value),
                    "%next%", Integer.toString(next));
        }
        return message("progress", "%track%", label, "%value%", Long.toString(value),
                "%earned%", join(earned), "%next%", Integer.toString(next));
    }

    /** The raw {@code achievements.yml} list for one track, or null when it is missing or not a list. */
    private List<?> configuredTiers(String track) {
        Object raw = plugin.getConfigService().get(feature, track);
        return raw instanceof List ? (List<?>) raw : null;
    }

    private static String join(List<Integer> values) {
        StringBuilder out = new StringBuilder();
        for (Integer value : values) {
            if (out.length() > 0) {
                out.append(", ");
            }
            out.append(value);
        }
        return out.toString();
    }

    private String message(String key, String... replacements) {
        return plugin.getMessages().getText("features.achievements." + key, replacements);
    }
}
