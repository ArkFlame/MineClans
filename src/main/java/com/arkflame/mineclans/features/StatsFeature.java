package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.tasks.PlaytimeTracker;

/** Shows a clan summary for /f stats [clan]: members, kills, level, bank, claims and power. */
public final class StatsFeature extends FeatureCommand {
    public static final String PERMISSION = "mineclans.stats";

    public StatsFeature(MineClans plugin) {
        super(plugin, "stats", "stats");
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
                send(player, "stats.invalid-faction");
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

    /** Runs on the database executor: reads member records, claim counts and Bukkit online state. */
    private List<String> lines(Faction faction) {
        boolean showBank = plugin.getConfigService().getBoolean(feature, "show-bank", true);
        List<Boolean> online = new ArrayList<>();
        int kills = 0;
        int deaths = 0;
        for (UUID memberId : faction.getMembers()) {
            // Same answer as OfflinePlayer.isOnline(), without building an offline player per member.
            online.add(Bukkit.getPlayer(memberId) != null);
            FactionPlayer member = plugin.getAPI().getFactionPlayer(memberId);
            if (member != null) {
                kills += member.getKills();
                deaths += member.getDeaths();
            }
        }
        boolean[] flags = new boolean[online.size()];
        for (int i = 0; i < flags.length; i++) {
            flags[i] = online.get(i);
        }
        int claims = plugin.getClaimedChunks().getClaimedChunkCount(faction.getId());
        int level = plugin.getClanLevelService().level(faction);

        List<String> lines = new ArrayList<>();
        lines.add(message("header", "%faction%", faction.getDisplayName()));
        lines.add(message("members", "%members%", Integer.toString(flags.length),
                "%online%", Integer.toString(ClanStats.countOnline(flags))));
        lines.add(message("combat", "%kills%", Integer.toString(kills),
                "%deaths%", Integer.toString(deaths), "%ratio%", ClanStats.ratio(kills, deaths)));
        lines.add(message("level", "%level%", Integer.toString(level)));
        if (showBank) {
            lines.add(message("bank", "%bank%", ClanStats.money(faction.getBalance())));
        }
        PlaytimeTracker tracker = plugin.getPlaytimeTracker();
        if (tracker != null && tracker.enabled()) {
            // Cache only: members whose total is still loading are left out of the sum.
            long total = 0L;
            for (UUID memberId : faction.getMembers()) {
                Long seconds = tracker.cachedTotal(memberId);
                if (seconds != null) {
                    total += seconds;
                }
            }
            lines.add(message("playtime", "%playtime%", PlaytimeFeature.format(plugin.getMessages(), total)));
        }
        lines.add(message("land", "%claims%", Integer.toString(claims),
                "%power%", Integer.toString(faction.getPower()),
                "%max_power%", Integer.toString(faction.getMaxPower())));
        return lines;
    }

    private String message(String key, String... replacements) {
        return plugin.getMessages().getText("features.stats." + key, replacements);
    }
}
