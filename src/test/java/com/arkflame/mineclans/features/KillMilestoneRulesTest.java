package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class KillMilestoneRulesTest {
    private static final List<Integer> DEFAULTS = Arrays.asList(10, 25, 50, 100);

    @Test
    public void exactHitOfAMilestoneIsReported() {
        assertEquals(Arrays.asList(10), KillMilestoneRules.crossed(9, 10, Arrays.asList(10, 25)));
    }

    @Test
    public void unchangedOrLowerCountReportsNothing() {
        assertTrue(KillMilestoneRules.crossed(10, 10, DEFAULTS).isEmpty());
        assertTrue(KillMilestoneRules.crossed(3, 9, DEFAULTS).isEmpty());
        assertTrue(KillMilestoneRules.crossed(12, 11, DEFAULTS).isEmpty());
    }

    @Test
    public void everyMilestoneSkippedInOneStepIsReportedInOrder() {
        assertEquals(Arrays.asList(10, 25), KillMilestoneRules.crossed(0, 30, Arrays.asList(25, 10, 50)));
    }

    @Test
    public void aMilestoneAlreadyPassedIsNotAnnouncedAgain() {
        assertTrue(KillMilestoneRules.crossed(10, 11, Arrays.asList(10)).isEmpty());
    }

    @Test
    public void missingOrNonListSettingFallsBackToTheDefaults() {
        assertEquals(DEFAULTS, KillMilestoneRules.parse(null));
        assertEquals(DEFAULTS, KillMilestoneRules.parse("twenty"));
    }

    @Test
    public void invalidEntriesAreDroppedAndTheRestSortedAndDeduplicated() {
        List<Object> configured = Arrays.asList(50, 0, -3, 10, 10, "x", 25);
        assertEquals(Arrays.asList(10, 25, 50), KillMilestoneRules.parse(configured));
    }

    @Test
    public void listIsCappedAtTheMaximumCount() {
        List<Object> configured = new ArrayList<>();
        for (int i = 1; i <= 15; i++) {
            configured.add(i * 10);
        }
        List<Integer> parsed = KillMilestoneRules.parse(configured);
        assertEquals(KillMilestoneRules.MAX_MILESTONES, parsed.size());
        assertEquals(Integer.valueOf(10), parsed.get(0));
    }

    @Test
    public void quotedNumbersAreReadLikePlainNumbers() {
        List<Object> configured = Arrays.asList("10", " 25 ", 50, "100");
        assertEquals(Arrays.asList(10, 25, 50, 100), KillMilestoneRules.parse(configured));
    }

    @Test
    public void quotedNonNumbersAndNonPositiveValuesAreDropped() {
        List<Object> configured = Arrays.asList("0", "-4", "10.5", "", "ten", "30");
        assertEquals(Arrays.asList(30), KillMilestoneRules.parse(configured));
    }

    @Test
    public void invalidEntriesAreListedForTheOneTimeWarning() {
        List<Object> configured = Arrays.asList("10", "ten", 0, "25.0", 40);
        assertEquals(Arrays.asList("ten", "0", "25.0"), KillMilestoneRules.invalidEntries(configured));
        assertTrue(KillMilestoneRules.invalidEntries(Arrays.asList("10", 25)).isEmpty());
        assertTrue(KillMilestoneRules.invalidEntries(null).isEmpty());
    }

    @Test
    public void eachInvalidEntryIsWarnedAboutOnlyOnce() {
        java.util.Set<String> seen = new java.util.HashSet<>();
        List<Object> configured = Arrays.asList("10", "ten", 0);
        assertEquals(Arrays.asList("ten", "0"), KillMilestoneRules.claimNewInvalid(seen, configured));
        assertTrue("same bad values on the next kill must not warn again",
                KillMilestoneRules.claimNewInvalid(seen, configured).isEmpty());
        assertEquals(Arrays.asList("nope"), KillMilestoneRules.claimNewInvalid(seen, Arrays.asList("nope")));
    }

    @Test
    public void emptyListDisablesAnnouncements() {
        List<Integer> parsed = KillMilestoneRules.parse(Collections.emptyList());
        assertTrue(parsed.isEmpty());
        assertTrue(KillMilestoneRules.crossed(0, 500, parsed).isEmpty());
    }
}
