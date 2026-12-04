package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.features.ClanCompareRules.Metric;
import com.arkflame.mineclans.features.ClanCompareRules.Row;
import com.arkflame.mineclans.features.ClanCompareRules.Side;
import com.arkflame.mineclans.providers.daos.sql.ClanTaskDAO.Totals;

public class TasksFeatureTest {

    /** Echoes the key and its placeholder pairs, so the tests can see which line was chosen and with which values. */
    private static final ReportText ECHO = (key, replacements) -> {
        StringBuilder out = new StringBuilder(key);
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            out.append(' ').append(replacements[i]).append('=').append(replacements[i + 1]);
        }
        return out.toString();
    };

    @Test
    public void tasksReportShowsHeaderTotalsRankAndNextUpgradeBar() {
        List<String> lines = TasksReport.lines("Wolves", new Totals(12, 7, 4, 1), 3, 20, ECHO);
        assertEquals(Arrays.asList(
                "header %faction%=Wolves",
                "tasks %value%=12",
                "quests %value%=7",
                "events %value%=4",
                "wins %value%=1",
                "rank %value%=3",
                "next %value%=12/20 %bar%=[######----]"), lines);
    }

    @Test
    public void tasksReportOfAClanWithNoTasksIsUnrankedWithNoPendingUpgrade() {
        List<String> lines = TasksReport.lines("Bears", Totals.ZERO, 0, null, ECHO);
        assertEquals(Arrays.asList(
                "header %faction%=Bears",
                "tasks %value%=0",
                "quests %value%=0",
                "events %value%=0",
                "wins %value%=0",
                "unranked",
                "next-none"), lines);
    }

    @Test
    public void nextRequirementIsTheSmallestTargetStillAboveTheClan() {
        assertEquals(Integer.valueOf(10), TasksReport.nextRequirement(Arrays.asList(25, 10, 0, 40), 9));
        assertEquals(Integer.valueOf(25), TasksReport.nextRequirement(Arrays.asList(25, 10, 0, 40), 10));
        assertEquals(null, TasksReport.nextRequirement(Arrays.asList(5, 10), 10));
        assertEquals(null, TasksReport.nextRequirement(Arrays.asList(0, 0), 3));
    }

    @Test
    public void progressBarFillsInTenthsAndClampsAtFull() {
        assertEquals("[----------]", TasksReport.bar(0, 20, 10));
        assertEquals("[#####-----]", TasksReport.bar(10, 20, 10));
        assertEquals("[##########]", TasksReport.bar(25, 20, 10));
    }

    @Test
    public void compareTasksRowIsLastAndOnlyWhenShown() {
        Side left = new Side(3, 1, 0, 2, 0, 0, 0, 9);
        Side right = new Side(3, 1, 0, 2, 0, 0, 0, 4);
        List<Row> without = ClanCompareRules.rows(left, right, true, false);
        assertFalse(hasMetric(without, Metric.TASKS));

        List<Row> with = ClanCompareRules.rows(left, right, true, true);
        Row last = with.get(with.size() - 1);
        assertEquals(Metric.TASKS, last.metric);
        assertEquals(ClanCompareRules.Lead.LEFT, last.lead);
        assertEquals(without.size() + 1, with.size());
    }

    @Test
    public void sevenArgumentSideReadsZeroTasks() {
        Side side = new Side(1, 0, 0, 0, 0, 0, 0);
        assertEquals(0, side.tasks);
    }

    @Test
    public void defaultStatsSourceReportsZeroTasks() {
        ClanStatsSource source = new ClanStatsSource() {
            @Override
            public UUID resolve(String text) {
                return null;
            }

            @Override
            public String displayName(UUID clanId) {
                return "x";
            }

            @Override
            public int members(UUID clanId) {
                return 0;
            }

            @Override
            public int online(UUID clanId) {
                return 0;
            }

            @Override
            public int kills(UUID clanId) {
                return 0;
            }

            @Override
            public int level(UUID clanId) {
                return 0;
            }

            @Override
            public double bank(UUID clanId) {
                return 0;
            }

            @Override
            public int chunks(UUID clanId) {
                return 0;
            }

            @Override
            public int power(UUID clanId) {
                return 0;
            }
        };
        assertEquals(0, source.tasks(UUID.randomUUID()));
    }

    @Test
    public void achievementTasksTrackIsReadAndListed() {
        assertTrue(Arrays.asList(AchievementReport.TRACKS).contains("tasks"));
        ClanStatsSource source = new ClanStatsSource() {
            @Override
            public UUID resolve(String text) {
                return null;
            }

            @Override
            public String displayName(UUID clanId) {
                return "x";
            }

            @Override
            public int members(UUID clanId) {
                return 0;
            }

            @Override
            public int online(UUID clanId) {
                return 0;
            }

            @Override
            public int kills(UUID clanId) {
                return 0;
            }

            @Override
            public int level(UUID clanId) {
                return 0;
            }

            @Override
            public double bank(UUID clanId) {
                return 0;
            }

            @Override
            public int chunks(UUID clanId) {
                return 0;
            }

            @Override
            public int power(UUID clanId) {
                return 0;
            }

            @Override
            public int tasks(UUID clanId) {
                return 60;
            }
        };
        assertEquals(60L, AchievementReport.value(source, UUID.randomUUID(), "tasks"));
        assertEquals(Arrays.asList(10, 50), ClanAchievementRules.earned(60L, Arrays.asList(10, 50, 100)));
    }

    @Test
    public void leaderboardAcceptsTheTasksSortOnly() {
        assertTrue(LeaderboardFeature.isSort("tasks"));
        assertTrue(LeaderboardFeature.isSort("TASKS"));
        assertTrue(LeaderboardFeature.isSort("score"));
        assertFalse(LeaderboardFeature.isSort("3"));
        assertFalse(LeaderboardFeature.isSort("wins"));
    }

    private static boolean hasMetric(List<Row> rows, Metric metric) {
        for (Row row : rows) {
            if (row.metric == metric) {
                return true;
            }
        }
        return false;
    }
}
