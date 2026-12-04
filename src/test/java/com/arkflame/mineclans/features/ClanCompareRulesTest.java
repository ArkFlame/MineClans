package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.junit.Test;

import com.arkflame.mineclans.features.ClanCompareRules.Lead;
import com.arkflame.mineclans.features.ClanCompareRules.Metric;
import com.arkflame.mineclans.features.ClanCompareRules.Row;
import com.arkflame.mineclans.features.ClanCompareRules.Side;

public class ClanCompareRulesTest {

    private static Side side(int members, int online, int kills, int level, double bank, int claims, int power) {
        return new Side(members, online, kills, level, bank, claims, power);
    }

    private static Side baseline() {
        return side(5, 2, 10, 3, 100.0, 12, 40);
    }

    @Test
    public void rowsFollowAFixedMetricOrderWhenTheBankIsShown() {
        List<Row> rows = ClanCompareRules.rows(baseline(), baseline(), true);

        assertEquals(java.util.Arrays.asList(Metric.MEMBERS, Metric.ONLINE, Metric.KILLS, Metric.LEVEL,
                Metric.BANK, Metric.CLAIMS, Metric.POWER), metrics(rows));
    }

    @Test
    public void theBankRowIsDroppedWhenTheServerHidesIt() {
        List<Row> rows = ClanCompareRules.rows(baseline(), baseline(), false);

        assertEquals(6, rows.size());
        assertEquals(false, metrics(rows).contains(Metric.BANK));
    }

    @Test
    public void theClanWithTheHigherValueLeadsThatRow() {
        Side strongKills = side(5, 2, 30, 3, 100.0, 12, 40);
        Side weakKills = side(5, 2, 4, 3, 100.0, 12, 40);

        Row kills = ClanCompareRules.rows(strongKills, weakKills, true).get(2);

        assertEquals(Metric.KILLS, kills.metric);
        assertEquals(Lead.LEFT, kills.lead);
        assertEquals(30.0, kills.left, 0.0);
        assertEquals(4.0, kills.right, 0.0);
    }

    @Test
    public void equalValuesAreATie() {
        for (Row row : ClanCompareRules.rows(baseline(), baseline(), true)) {
            assertEquals(row.metric + " should tie", Lead.TIE, row.lead);
        }
    }

    @Test
    public void rightSideCanLeadAndZeroAgainstZeroIsATie() {
        Side empty = side(0, 0, 0, 0, 0.0, 0, 0);
        Side powerful = side(5, 2, 10, 3, 100.0, 12, 90);

        List<Row> rows = ClanCompareRules.rows(empty, powerful, true);

        assertEquals(Lead.RIGHT, rows.get(6).lead);
        assertEquals(Lead.TIE, ClanCompareRules.lead(0.0, 0.0));
        assertEquals(Lead.RIGHT, rows.get(0).lead);
    }

    @Test
    public void bankIsComparedToTheCent() {
        Side richer = side(5, 2, 10, 3, 100.51, 12, 40);
        Side poorer = side(5, 2, 10, 3, 100.50, 12, 40);

        Row bank = ClanCompareRules.rows(richer, poorer, true).get(4);

        assertEquals(Metric.BANK, bank.metric);
        assertEquals(Lead.LEFT, bank.lead);
    }

    @Test
    public void leadCountsTallyEachSideAcrossTheRows() {
        Side left = side(9, 4, 50, 7, 500.0, 30, 80);
        Side right = side(2, 4, 5, 1, 10.0, 3, 20);

        List<Row> rows = ClanCompareRules.rows(left, right, true);

        assertEquals(6, ClanCompareRules.countLeads(rows, Lead.LEFT));
        assertEquals(0, ClanCompareRules.countLeads(rows, Lead.RIGHT));
        assertEquals(1, ClanCompareRules.countLeads(rows, Lead.TIE));
    }

    private static List<Metric> metrics(List<Row> rows) {
        java.util.List<Metric> out = new java.util.ArrayList<>();
        for (Row row : rows) {
            out.add(row.metric);
        }
        return out;
    }
}
