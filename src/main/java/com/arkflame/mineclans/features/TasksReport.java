package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.List;

import com.arkflame.mineclans.providers.daos.sql.ClanTaskDAO.Totals;

/**
 * Formatting for {@code /f tasks}: a header, the clan's TASKS total and its three parts, its rank among clans, and a
 * progress bar toward the next upgrade that waits on tasks. Pure, so the lines are testable without a server; the
 * totals and rank come from the task table on the database lane.
 */
public final class TasksReport {
    /** Cells in the progress bar. */
    static final int BAR_LENGTH = 10;

    private TasksReport() {
    }

    /**
     * Header, the four totals, the rank ({@code rank} of zero means unranked), then the next-upgrade line. A
     * {@code nextRequired} of null means no upgrade is waiting on tasks.
     */
    public static List<String> lines(String clanName, Totals totals, int rank, Integer nextRequired, ReportText text) {
        List<String> lines = new ArrayList<>();
        lines.add(text.text("header", "%faction%", clanName));
        lines.add(text.text("tasks", "%value%", Integer.toString(totals.tasks)));
        lines.add(text.text("quests", "%value%", Integer.toString(totals.quests)));
        lines.add(text.text("events", "%value%", Integer.toString(totals.events)));
        lines.add(text.text("wins", "%value%", Integer.toString(totals.wins)));
        lines.add(rank > 0 ? text.text("rank", "%value%", Integer.toString(rank)) : text.text("unranked"));
        if (nextRequired != null && nextRequired > totals.tasks) {
            lines.add(text.text("next", "%value%", totals.tasks + "/" + nextRequired,
                    "%bar%", bar(totals.tasks, nextRequired, BAR_LENGTH)));
        } else {
            lines.add(text.text("next-none"));
        }
        return lines;
    }

    /**
     * The smallest positive task requirement still above the clan's count, or null when none is above it. Zero
     * requirements (upgrades without a tasks rule) are ignored.
     */
    public static Integer nextRequirement(Iterable<Integer> requirements, int current) {
        Integer best = null;
        for (Integer required : requirements) {
            if (required == null || required <= 0 || required <= current) {
                continue;
            }
            if (best == null || required < best) {
                best = required;
            }
        }
        return best;
    }

    /** A bracketed bar of {@code length} cells, filled by {@code current / required}, clamped to full. */
    public static String bar(int current, int required, int length) {
        int filled = required <= 0 ? length : (int) Math.min(length, (long) Math.max(0, current) * length / required);
        StringBuilder bar = new StringBuilder("[");
        for (int i = 0; i < length; i++) {
            bar.append(i < filled ? '#' : '-');
        }
        return bar.append(']').toString();
    }
}
