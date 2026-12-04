package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.List;

import com.arkflame.mineclans.providers.daos.sql.ClanTaskDAO.Totals;

/**
 * Formatting for {@code /f tasks}: the clan's TASKS total and its three parts. Pure, so the lines are testable without
 * a server; the totals come from the task table on the database lane.
 */
public final class TasksReport {

    private TasksReport() {
    }

    /** Header, then one line each for tasks, quests, events and event wins. */
    public static List<String> lines(String clanName, Totals totals, ReportText text) {
        List<String> lines = new ArrayList<>();
        lines.add(text.text("header", "%faction%", clanName));
        lines.add(text.text("tasks", "%value%", Integer.toString(totals.tasks)));
        lines.add(text.text("quests", "%value%", Integer.toString(totals.quests)));
        lines.add(text.text("events", "%value%", Integer.toString(totals.events)));
        lines.add(text.text("wins", "%value%", Integer.toString(totals.wins)));
        return lines;
    }
}
