package com.arkflame.mineclans.events;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

import com.arkflame.mineclans.events.BloodbathRules.Verdict;

public class BloodbathRulesTest {

    private static Verdict judge(String killer, String victim, boolean allied, boolean alliesCount,
            boolean revealed, long last, long now, long cooldown) {
        return BloodbathRules.judgeKill(killer, victim, allied, alliesCount, revealed, last, now, cooldown);
    }

    @Test
    public void plainEnemyKillCounts() {
        assertEquals(Verdict.COUNTED, judge("red", "blue", false, false, true, BloodbathRules.NEVER, 1000, 60000));
    }

    @Test
    public void missingClansNeverCount() {
        assertEquals(Verdict.NO_KILLER_CLAN, judge(null, "blue", false, false, true, BloodbathRules.NEVER, 0, 0));
        assertEquals(Verdict.NO_VICTIM_CLAN, judge("red", null, false, false, true, BloodbathRules.NEVER, 0, 0));
    }

    @Test
    public void sameClanKillDoesNotCount() {
        assertEquals(Verdict.SAME_CLAN, judge("red", "red", false, false, true, BloodbathRules.NEVER, 0, 0));
    }

    @Test
    public void allyKillCountsOnlyWhenConfigured() {
        assertEquals(Verdict.ALLY_NOT_ALLOWED, judge("red", "blue", true, false, true, BloodbathRules.NEVER, 0, 0));
        assertEquals(Verdict.COUNTED, judge("red", "blue", true, true, true, BloodbathRules.NEVER, 0, 0));
    }

    @Test
    public void unrevealedVictimDoesNotCount() {
        assertEquals(Verdict.VICTIM_NOT_REVEALED, judge("red", "blue", false, false, false, BloodbathRules.NEVER, 0, 0));
    }

    @Test
    public void repeatVictimInsideCooldownDoesNotCount() {
        assertEquals(Verdict.ON_COOLDOWN, judge("red", "blue", false, false, true, 1000, 30999, 30000));
    }

    @Test
    public void repeatVictimAfterCooldownCounts() {
        assertEquals(Verdict.COUNTED, judge("red", "blue", false, false, true, 1000, 31000, 30000));
    }

    @Test
    public void zeroCooldownDisablesRepeatCheck() {
        assertEquals(Verdict.COUNTED, judge("red", "blue", false, false, true, 1000, 1001, 0));
    }

    @Test
    public void noWinnerWhenNobodyHasAKill() {
        assertNull(BloodbathRules.winner(new HashMap<String, Long>(), new HashMap<String, Long>()));
        Map<String, Long> zero = new HashMap<>();
        zero.put("red", 0L);
        assertNull(BloodbathRules.winner(zero, new HashMap<String, Long>()));
    }

    @Test
    public void mostKillsWins() {
        Map<String, Long> kills = new HashMap<>();
        kills.put("red", 3L);
        kills.put("blue", 5L);
        kills.put("green", 4L);
        assertEquals("blue", BloodbathRules.winner(kills, new HashMap<String, Long>()));
    }

    @Test
    public void tieGoesToEarliestToReachMax() {
        Map<String, Long> kills = new HashMap<>();
        kills.put("red", 5L);
        kills.put("blue", 5L);
        Map<String, Long> reached = new HashMap<>();
        reached.put("red", 900L);
        reached.put("blue", 400L);
        assertEquals("blue", BloodbathRules.winner(kills, reached));
    }

    @Test
    public void tieWithoutTimesSortsByIdDeterministically() {
        Map<String, Long> kills = new HashMap<>();
        kills.put("zeta", 2L);
        kills.put("alpha", 2L);
        assertEquals("alpha", BloodbathRules.winner(kills, new HashMap<String, Long>()));
    }

    @Test
    public void tallyCountsAndPicksWinner() {
        BloodbathRules.Tally tally = new BloodbathRules.Tally();
        assertNull(tally.winner());
        tally.recordKill("red", 100);
        tally.recordKill("blue", 200);
        tally.recordKill("blue", 300);
        assertEquals(2L, tally.killsOf("blue"));
        assertEquals("blue", tally.winner());
        tally.reset();
        assertEquals(0L, tally.killsOf("blue"));
        assertNull(tally.winner());
    }

    @Test
    public void tallyIsExactUnderConcurrentKills() throws InterruptedException {
        final BloodbathRules.Tally tally = new BloodbathRules.Tally();
        Thread[] threads = new Thread[4];
        for (int i = 0; i < threads.length; i++) {
            threads[i] = new Thread(new Runnable() {
                @Override
                public void run() {
                    for (int n = 0; n < 1000; n++) {
                        tally.recordKill("red", n);
                    }
                }
            });
            threads[i].start();
        }
        for (Thread thread : threads) {
            thread.join();
        }
        assertEquals(4000L, tally.killsOf("red"));
    }
}
