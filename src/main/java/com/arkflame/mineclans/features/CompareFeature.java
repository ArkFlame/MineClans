package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.features.ClanCompareRules.Lead;
import com.arkflame.mineclans.features.ClanCompareRules.Metric;
import com.arkflame.mineclans.features.ClanCompareRules.Row;
import com.arkflame.mineclans.features.ClanCompareRules.Side;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/**
 * {@code /f compare <clan> <clan>}: the clan summary of {@code /f stats} side by side, with the leading side marked on
 * each row. Read-only, so the sender does not need a clan. Reads run on the database executor.
 */
public final class CompareFeature extends FeatureCommand {
    public static final String PERMISSION = "mineclans.compare";

    public CompareFeature(MineClans plugin) {
        super(plugin, "compare", "compare");
    }

    @Override
    public void execute(Player player, String[] args) {
        if (!player.hasPermission(PERMISSION)) {
            send(player, "no-permission");
            return;
        }
        if (args.length < 2) {
            send(player, "usage");
            return;
        }
        Faction left = resolve(args[0]);
        Faction right = resolve(args[1]);
        if (left == null || right == null) {
            send(player, "invalid-faction");
            return;
        }
        if (left.getId().equals(right.getId())) {
            send(player, "same-clan");
            return;
        }
        query(player, () -> lines(left, right), lines -> {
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

    /** Runs on the database executor: member kills and claim counts, plus Bukkit online state. */
    private List<String> lines(Faction left, Faction right) {
        boolean showBank = plugin.getConfigService().getBoolean(feature, "show-bank", true);
        List<Row> rows = ClanCompareRules.rows(side(left), side(right), showBank);

        List<String> lines = new ArrayList<>();
        lines.add(message("header", "%left%", left.getDisplayName(), "%right%", right.getDisplayName()));
        for (Row row : rows) {
            lines.add(message("line", "%metric%", message("metric-" + row.metric.name().toLowerCase(java.util.Locale.ROOT)),
                    "%left%", colour(row.lead, true) + format(row.metric, row.left),
                    "%right%", colour(row.lead, false) + format(row.metric, row.right)));
        }
        lines.add(message("score", "%left_wins%", Integer.toString(ClanCompareRules.countLeads(rows, Lead.LEFT)),
                "%right_wins%", Integer.toString(ClanCompareRules.countLeads(rows, Lead.RIGHT)),
                "%ties%", Integer.toString(ClanCompareRules.countLeads(rows, Lead.TIE))));
        return lines;
    }

    private Side side(Faction faction) {
        int kills = 0;
        int online = 0;
        List<UUID> members = new ArrayList<>(faction.getMembers());
        for (UUID memberId : members) {
            if (Bukkit.getPlayer(memberId) != null) {
                online++;
            }
            FactionPlayer member = plugin.getAPI().getFactionPlayer(memberId);
            if (member != null) {
                kills += member.getKills();
            }
        }
        int claims = plugin.getClaimedChunks().getClaimedChunkCount(faction.getId());
        int level = plugin.getClanLevelService().level(faction);
        return new Side(members.size(), online, kills, level, faction.getBalance(), claims, faction.getPower());
    }

    /** Green for the side that leads, red for the other, yellow on a tie. */
    private static String colour(Lead lead, boolean leftSide) {
        if (lead == Lead.TIE) {
            return "&e";
        }
        boolean leads = (lead == Lead.LEFT) == leftSide;
        return leads ? "&a" : "&c";
    }

    private static String format(Metric metric, double value) {
        if (metric == Metric.BANK) {
            return ClanStats.money(value);
        }
        return Long.toString(Math.round(value));
    }

    private String message(String key, String... replacements) {
        return plugin.getMessages().getText("features.compare." + key, replacements);
    }
}
