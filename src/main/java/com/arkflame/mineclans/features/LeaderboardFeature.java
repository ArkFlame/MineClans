package com.arkflame.mineclans.features;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;

public final class LeaderboardFeature extends FeatureCommand {
    private static final int PAGE_SIZE = 10;

    public LeaderboardFeature(MineClans plugin) {
        super(plugin, "top", "leaderboard");
    }

    static int offset(String page) {
        try {
            int number = Integer.parseInt(page);
            return number >= 1 && number <= 1000 ? (number - 1) * PAGE_SIZE : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    @Override
    public void execute(Player player, String[] args) {
        int start = args.length == 0 ? 0 : offset(args[0]);
        if (start < 0 || args.length > 1) {
            send(player, "leaderboard.usage");
            return;
        }
        query(player, () -> plugin.getDatabaseProvider().getScoreDAO().getTop(PAGE_SIZE, start), entries -> {
            if (entries.isEmpty()) {
                send(player, "leaderboard.empty");
                return;
            }
            send(player, "leaderboard.header", "%page%", Integer.toString(start / PAGE_SIZE + 1));
            int rank = start;
            for (String[] entry : entries) {
                send(player, "leaderboard.row", "%rank%", Integer.toString(++rank),
                        "%clan%", entry[0], "%score%", entry[1], "%kills%", entry[2]);
            }
        });
    }

    @Override
    public List<String> complete(Player player, String[] args) {
        return args.length == 1 ? Arrays.asList("1", "2", "3") : Collections.emptyList();
    }
}
