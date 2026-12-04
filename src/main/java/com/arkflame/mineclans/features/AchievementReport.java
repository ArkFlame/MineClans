package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Formatting for {@code /f achievements}: one line per configured track, read from the clan's current numbers and
 * the cleaned tier lists. Pure, like {@link CompareReport}.
 */
public final class AchievementReport {

    /** Track keys in print order. A track whose tier list is empty or absent is skipped. */
    static final String[] TRACKS = {"kills", "level", "claims", "members", "tasks"};

    private AchievementReport() {
    }

    public static List<String> lines(ClanStatsSource source, UUID clanId, Map<String, List<Integer>> tiers,
            ReportText text) {
        return lines(source, clanId, tiers, null, text);
    }

    /** Same as above, with the clan's earned title on a line after the header when it has one. */
    public static List<String> lines(ClanStatsSource source, UUID clanId, Map<String, List<Integer>> tiers,
            String title, ReportText text) {
        List<String> lines = new ArrayList<>();
        lines.add(text.text("header", "%faction%", source.displayName(clanId)));
        if (title != null) {
            lines.add(text.text("title", "%title%", title));
        }
        for (String track : TRACKS) {
            List<Integer> trackTiers = tiers.get(track);
            if (trackTiers == null || trackTiers.isEmpty()) {
                continue;
            }
            lines.add(trackLine(track, value(source, clanId, track), trackTiers, text));
        }
        return lines;
    }

    static long value(ClanStatsSource source, UUID clanId, String track) {
        switch (track) {
            case "kills":
                return source.kills(clanId);
            case "level":
                return source.level(clanId);
            case "claims":
                return source.chunks(clanId);
            case "members":
                return source.members(clanId);
            case "tasks":
                return source.tasks(clanId);
            default:
                return 0L;
        }
    }

    static String trackLine(String track, long value, List<Integer> tiers, ReportText text) {
        String label = text.text("track-" + track);
        List<Integer> earned = ClanAchievementRules.earned(value, tiers);
        int next = ClanAchievementRules.next(value, tiers);
        if (next == -1) {
            return text.text("max", "%track%", label, "%value%", Long.toString(value));
        }
        if (earned.isEmpty()) {
            return text.text("none", "%track%", label, "%value%", Long.toString(value),
                    "%next%", Integer.toString(next));
        }
        return text.text("progress", "%track%", label, "%value%", Long.toString(value),
                "%earned%", join(earned), "%next%", Integer.toString(next));
    }

    static String join(List<Integer> values) {
        StringBuilder out = new StringBuilder();
        for (Integer value : values) {
            if (out.length() > 0) {
                out.append(", ");
            }
            out.append(value);
        }
        return out.toString();
    }
}
