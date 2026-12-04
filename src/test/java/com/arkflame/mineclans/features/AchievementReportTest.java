package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.Test;

public class AchievementReportTest {

    private static final UUID CLAN = new UUID(7L, 7L);

    private static final ReportText TEXTS = (key, replacements) -> {
        StringBuilder sb = new StringBuilder(key);
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            sb.append('|').append(replacements[i].replace("%", "")).append('=').append(replacements[i + 1]);
        }
        return sb.toString();
    };

    /** Only the four achievement numbers matter here; the other source reads are unused. */
    private static ClanStatsSource stats(int kills, int level, int chunks, int members) {
        return new ClanStatsSource() {
            @Override public UUID resolve(String text) { return null; }
            @Override public String displayName(UUID clanId) { return "Alpha"; }
            @Override public int members(UUID clanId) { return members; }
            @Override public int online(UUID clanId) { return 0; }
            @Override public int kills(UUID clanId) { return kills; }
            @Override public int level(UUID clanId) { return level; }
            @Override public double bank(UUID clanId) { return 0; }
            @Override public int chunks(UUID clanId) { return chunks; }
            @Override public int power(UUID clanId) { return 0; }
        };
    }

    private static Map<String, List<Integer>> tiers(Object... pairs) {
        Map<String, List<Integer>> out = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            out.put((String) pairs[i], Arrays.asList((Integer[]) pairs[i + 1]));
        }
        return out;
    }

    @Test
    public void headerNamesTheClanAndTracksPrintInFixedOrder() {
        Map<String, List<Integer>> all = tiers(
                "kills", new Integer[] {10, 50},
                "level", new Integer[] {2},
                "claims", new Integer[] {10},
                "members", new Integer[] {5});

        List<String> lines = AchievementReport.lines(stats(0, 0, 0, 0), CLAN, all, TEXTS);

        assertEquals("header|faction=Alpha", lines.get(0));
        assertEquals(5, lines.size());
        assertEquals("none|track=track-kills|value=0|next=10", lines.get(1));
        assertEquals("none|track=track-level|value=0|next=2", lines.get(2));
        assertEquals("none|track=track-claims|value=0|next=10", lines.get(3));
        assertEquals("none|track=track-members|value=0|next=5", lines.get(4));
    }

    @Test
    public void betweenTiersShowsEarnedListAndNextThreshold() {
        List<String> lines = AchievementReport.lines(stats(60, 0, 0, 0), CLAN,
                tiers("kills", new Integer[] {10, 50, 100}), TEXTS);

        assertEquals("progress|track=track-kills|value=60|earned=10, 50|next=100", lines.get(1));
    }

    @Test
    public void aboveEveryTierIsMax() {
        List<String> lines = AchievementReport.lines(stats(0, 9, 0, 0), CLAN,
                tiers("level", new Integer[] {2, 5}), TEXTS);

        assertEquals("max|track=track-level|value=9", lines.get(1));
    }

    @Test
    public void exactlyOnAThresholdCountsAsReached() {
        List<String> lines = AchievementReport.lines(stats(0, 0, 200, 0), CLAN,
                tiers("claims", new Integer[] {10, 200}), TEXTS);

        assertEquals("max|track=track-claims|value=200", lines.get(1));
    }

    @Test
    public void emptyOrMissingTrackIsSkipped() {
        Map<String, List<Integer>> only = new LinkedHashMap<>();
        only.put("kills", Collections.<Integer>emptyList());
        only.put("members", Arrays.asList(5));

        List<String> lines = AchievementReport.lines(stats(0, 0, 0, 12), CLAN, only, TEXTS);

        assertEquals(2, lines.size());
        assertEquals("max|track=track-members|value=12", lines.get(1));
    }

    @Test
    public void earnedTitleSitsUnderTheHeaderOnlyWhenPresent() {
        Map<String, List<Integer>> all = tiers("kills", new Integer[] {10});

        List<String> withTitle = AchievementReport.lines(stats(12, 0, 0, 0), CLAN, all, "Slayer", TEXTS);
        List<String> withoutTitle = AchievementReport.lines(stats(12, 0, 0, 0), CLAN, all, null, TEXTS);

        assertEquals("header|faction=Alpha", withTitle.get(0));
        assertEquals("title|title=Slayer", withTitle.get(1));
        assertEquals(2, withoutTitle.size());
        assertEquals("header|faction=Alpha", withoutTitle.get(0));
    }

    @Test
    public void tierListIsCleanedBeforeUse() {
        // Unsorted, duplicated and non-positive values are normalised by ClanAchievementRules.parse.
        Map<String, List<Integer>> messy = new LinkedHashMap<>();
        messy.put("kills", ClanAchievementRules.parse(Arrays.asList(50, "10", 10, -3, "x")));

        List<String> lines = AchievementReport.lines(stats(12, 0, 0, 0), CLAN, messy, TEXTS);

        assertEquals("progress|track=track-kills|value=12|earned=10|next=50", lines.get(1));
    }
}
