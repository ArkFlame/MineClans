package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.Test;

public class CompareReportTest {

    private static final UUID ALPHA = new UUID(0L, 1L);
    private static final UUID BETA = new UUID(0L, 2L);

    /** Fake source with fixed numbers per clan. Bank and power are only read by the compare report. */
    private static final class FakeStats implements ClanStatsSource {
        final Map<String, UUID> byName = new HashMap<>();
        final Map<UUID, Object[]> data = new HashMap<>();

        FakeStats clan(String name, UUID id, String display, int members, int online, int kills, int level,
                double bank, int chunks, int power) {
            byName.put(name.toLowerCase(), id);
            data.put(id, new Object[] {display, members, online, kills, level, bank, chunks, power});
            return this;
        }

        @Override public UUID resolve(String text) { return byName.get(text.toLowerCase()); }
        @Override public String displayName(UUID clanId) { return (String) data.get(clanId)[0]; }
        @Override public int members(UUID clanId) { return (Integer) data.get(clanId)[1]; }
        @Override public int online(UUID clanId) { return (Integer) data.get(clanId)[2]; }
        @Override public int kills(UUID clanId) { return (Integer) data.get(clanId)[3]; }
        @Override public int level(UUID clanId) { return (Integer) data.get(clanId)[4]; }
        @Override public double bank(UUID clanId) { return (Double) data.get(clanId)[5]; }
        @Override public int chunks(UUID clanId) { return (Integer) data.get(clanId)[6]; }
        @Override public int power(UUID clanId) { return (Integer) data.get(clanId)[7]; }
    }

    /** Renders a text key and its replacements in order, so assertions show exactly what was asked for. */
    private static final ReportText TEXTS = (key, replacements) -> {
        StringBuilder sb = new StringBuilder(key);
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            sb.append('|').append(replacements[i].replace("%", "")).append('=').append(replacements[i + 1]);
        }
        return sb.toString();
    };

    private static FakeStats twoClans() {
        return new FakeStats()
                .clan("Alpha", ALPHA, "Alpha", 5, 2, 30, 3, 100.51, 12, 40)
                .clan("Beta", BETA, "Beta", 5, 2, 4, 3, 100.50, 12, 40);
    }

    @Test
    public void leaderIsGreenAndTheTrailingSideIsRed() {
        List<String> lines = CompareReport.lines(twoClans(), ALPHA, BETA, true, TEXTS);

        assertEquals("line|metric=metric-kills|left=&a30|right=&c4", lines.get(3));
    }

    @Test
    public void equalValuesAreYellowOnBothSides() {
        List<String> lines = CompareReport.lines(twoClans(), ALPHA, BETA, true, TEXTS);

        assertEquals("line|metric=metric-members|left=&e5|right=&e5", lines.get(1));
        assertEquals("line|metric=metric-level|left=&e3|right=&e3", lines.get(4));
    }

    @Test
    public void bankRowAppearsWithMoneyFormattingWhenShown() {
        List<String> lines = CompareReport.lines(twoClans(), ALPHA, BETA, true, TEXTS);

        assertEquals("line|metric=metric-bank|left=&a100.51|right=&c100.50", lines.get(5));
        assertEquals("score|left_wins=2|right_wins=0|ties=5", lines.get(8));
        assertEquals(9, lines.size());
    }

    @Test
    public void showBankOffDropsTheBankRowAndItsScoreCount() {
        List<String> lines = CompareReport.lines(twoClans(), ALPHA, BETA, false, TEXTS);

        for (String line : lines) {
            assertTrue("bank must not leak: " + line, !line.contains("metric-bank") && !line.contains("100."));
        }
        assertEquals(8, lines.size());
        // Bank no longer counted, so the 100.51 vs 100.50 lead cannot be inferred from the score.
        assertEquals("score|left_wins=1|right_wins=0|ties=5", lines.get(7));
    }

    @Test
    public void headerNamesBothClans() {
        List<String> lines = CompareReport.lines(twoClans(), ALPHA, BETA, true, TEXTS);

        assertEquals("header|left=Alpha|right=Beta", lines.get(0));
    }

    @Test
    public void unknownClanIsInvalidFaction() {
        CompareReport.Plan plan = CompareReport.plan(new String[] {"Alpha", "Ghosts"}, twoClans());

        assertEquals("invalid-faction", plan.error);
        assertNull(plan.left);
        assertNull(plan.right);
    }

    @Test
    public void sameClanTwiceIsRefusedEvenWhenSpelledDifferently() {
        CompareReport.Plan plan = CompareReport.plan(new String[] {"Alpha", "ALPHA"}, twoClans());

        assertEquals("same-clan", plan.error);
    }

    @Test
    public void missingSecondArgumentIsUsage() {
        assertEquals("usage", CompareReport.plan(new String[] {"Alpha"}, twoClans()).error);
        assertEquals("usage", CompareReport.plan(new String[0], twoClans()).error);
    }

    @Test
    public void validArgumentsResolveBothClans() {
        CompareReport.Plan plan = CompareReport.plan(new String[] {"Alpha", "beta", "ignored"}, twoClans());

        assertNull(plan.error);
        assertEquals(ALPHA, plan.left);
        assertEquals(BETA, plan.right);
    }

    @Test
    public void metricOrderIsStableAcrossAllRows() {
        List<String> lines = CompareReport.lines(twoClans(), ALPHA, BETA, true, TEXTS);
        List<String> keys = new ArrayList<>();
        for (String line : lines.subList(1, lines.size() - 1)) {
            keys.add(line.split("\\|")[1]);
        }
        assertEquals(Arrays.asList("metric=metric-members", "metric=metric-online", "metric=metric-kills",
                "metric=metric-level", "metric=metric-bank", "metric=metric-claims", "metric=metric-power"), keys);
    }
}
