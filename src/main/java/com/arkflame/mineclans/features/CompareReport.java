package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.arkflame.mineclans.features.ClanCompareRules.Lead;
import com.arkflame.mineclans.features.ClanCompareRules.Metric;
import com.arkflame.mineclans.features.ClanCompareRules.Row;
import com.arkflame.mineclans.features.ClanCompareRules.Side;

/**
 * Argument checks, data gathering and line formatting for {@code /f compare}. Pure: every number comes from a
 * {@link ClanStatsSource} and every line text from a {@link ReportText}, so the output is testable without a server.
 */
public final class CompareReport {

    private CompareReport() {
    }

    /** The outcome of reading the command arguments. {@code error} is a message key, or null when both clans are valid. */
    public static final class Plan {
        public final String error;
        public final UUID left;
        public final UUID right;

        Plan(String error, UUID left, UUID right) {
            this.error = error;
            this.left = left;
            this.right = right;
        }
    }

    /** Checks the arguments in the order the command reports them: usage, unknown clan, same clan. */
    public static Plan plan(String[] args, ClanStatsSource source) {
        if (args.length < 2) {
            return new Plan("usage", null, null);
        }
        UUID left = source.resolve(args[0]);
        UUID right = source.resolve(args[1]);
        if (left == null || right == null) {
            return new Plan("invalid-faction", null, null);
        }
        if (left.equals(right)) {
            return new Plan("same-clan", null, null);
        }
        return new Plan(null, left, right);
    }

    /** Gathers the compared numbers for one clan. */
    public static Side side(ClanStatsSource source, UUID clanId) {
        return new Side(source.members(clanId), source.online(clanId), source.kills(clanId), source.level(clanId),
                source.bank(clanId), source.chunks(clanId), source.power(clanId), source.tasks(clanId));
    }

    /** The full side-by-side output: header, one line per metric, then the score. Bank is left out when hidden. */
    public static List<String> lines(ClanStatsSource source, UUID left, UUID right, boolean showBank,
            ReportText text) {
        return lines(source, left, right, showBank, false, text);
    }

    /** As above, with the TASKS row after power when {@code showTasks} is set. */
    public static List<String> lines(ClanStatsSource source, UUID left, UUID right, boolean showBank,
            boolean showTasks, ReportText text) {
        List<Row> rows = ClanCompareRules.rows(side(source, left), side(source, right), showBank, showTasks);

        List<String> lines = new ArrayList<>();
        lines.add(text.text("header", "%left%", source.displayName(left), "%right%", source.displayName(right)));
        for (Row row : rows) {
            lines.add(text.text("line", "%metric%", text.text("metric-" + row.metric.name().toLowerCase(Locale.ROOT)),
                    "%left%", colour(row.lead, true) + format(row.metric, row.left),
                    "%right%", colour(row.lead, false) + format(row.metric, row.right)));
        }
        lines.add(text.text("score",
                "%left_wins%", Integer.toString(ClanCompareRules.countLeads(rows, Lead.LEFT)),
                "%right_wins%", Integer.toString(ClanCompareRules.countLeads(rows, Lead.RIGHT)),
                "%ties%", Integer.toString(ClanCompareRules.countLeads(rows, Lead.TIE))));
        return lines;
    }

    /** Green for the side that leads, red for the other, yellow on a tie. */
    static String colour(Lead lead, boolean leftSide) {
        if (lead == Lead.TIE) {
            return "&e";
        }
        boolean leads = (lead == Lead.LEFT) == leftSide;
        return leads ? "&a" : "&c";
    }

    static String format(Metric metric, double value) {
        if (metric == Metric.BANK) {
            return ClanStats.money(value);
        }
        return Long.toString(Math.round(value));
    }
}
