package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure side-by-side rules for {@code /f compare <clan> <clan>}. The caller reads each clan's numbers on the database
 * executor and hands them in as plain values, so the rules run without a server. Every metric is higher-is-better; a
 * tie leads neither side.
 */
public final class ClanCompareRules {

    private ClanCompareRules() {
    }

    /** The compared metrics, in the order the command prints them. */
    public enum Metric {
        MEMBERS, ONLINE, KILLS, LEVEL, BANK, CLAIMS, POWER, TASKS
    }

    /** Which clan a row favours. */
    public enum Lead {
        LEFT, RIGHT, TIE
    }

    /** The numbers for one clan. */
    public static final class Side {
        public final int members;
        public final int online;
        public final int kills;
        public final int level;
        public final double bank;
        public final int claims;
        public final int power;
        public final int tasks;

        public Side(int members, int online, int kills, int level, double bank, int claims, int power) {
            this(members, online, kills, level, bank, claims, power, 0);
        }

        public Side(int members, int online, int kills, int level, double bank, int claims, int power, int tasks) {
            this.members = members;
            this.online = online;
            this.kills = kills;
            this.level = level;
            this.bank = bank;
            this.claims = claims;
            this.power = power;
            this.tasks = tasks;
        }
    }

    /** One compared metric with both values and the side that leads it. */
    public static final class Row {
        public final Metric metric;
        public final double left;
        public final double right;
        public final Lead lead;

        Row(Metric metric, double left, double right) {
            this.metric = metric;
            this.left = left;
            this.right = right;
            this.lead = lead(left, right);
        }
    }

    /**
     * One row per metric in {@link Metric} order. The bank row is left out when the server hides bank balances, so a
     * hidden balance cannot leak through who leads.
     */
    public static List<Row> rows(Side left, Side right, boolean showBank) {
        return rows(left, right, showBank, false);
    }

    /** As {@link #rows(Side, Side, boolean)}, with the TASKS row last when {@code showTasks} is set. */
    public static List<Row> rows(Side left, Side right, boolean showBank, boolean showTasks) {
        List<Row> rows = new ArrayList<>();
        rows.add(new Row(Metric.MEMBERS, left.members, right.members));
        rows.add(new Row(Metric.ONLINE, left.online, right.online));
        rows.add(new Row(Metric.KILLS, left.kills, right.kills));
        rows.add(new Row(Metric.LEVEL, left.level, right.level));
        if (showBank) {
            rows.add(new Row(Metric.BANK, left.bank, right.bank));
        }
        rows.add(new Row(Metric.CLAIMS, left.claims, right.claims));
        rows.add(new Row(Metric.POWER, left.power, right.power));
        if (showTasks) {
            rows.add(new Row(Metric.TASKS, left.tasks, right.tasks));
        }
        return Collections.unmodifiableList(rows);
    }

    /** Higher value leads; equal values tie. */
    public static Lead lead(double left, double right) {
        if (left > right) {
            return Lead.LEFT;
        }
        if (right > left) {
            return Lead.RIGHT;
        }
        return Lead.TIE;
    }

    /** How many rows end with {@code side} leading. */
    public static int countLeads(List<Row> rows, Lead side) {
        int count = 0;
        for (Row row : rows) {
            if (row.lead == side) {
                count++;
            }
        }
        return count;
    }
}
