package com.arkflame.mineclans.models;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.Field;
import java.util.HashSet;
import java.util.UUID;

import org.junit.Test;

/**
 * Kill and death tallies on the member and the clan models, without a server. A kill of the same victim counts once,
 * a different victim counts again, and a death lowers power to the floor at most.
 */
public class KillAndDeathTallyTest {

    private static final UUID VICTIM_ONE = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID VICTIM_TWO = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Test
    public void memberKillCountsOncePerVictim() {
        FactionPlayer member = new FactionPlayer(UUID.randomUUID());
        assertTrue(member.addKill(VICTIM_ONE));
        assertFalse(member.addKill(VICTIM_ONE));
        assertEquals(1, member.getKills());
        assertTrue(member.addKill(VICTIM_TWO));
        assertEquals(2, member.getKills());
    }

    @Test
    public void memberKillsAreTalliedSeparatelyForEachMember() {
        FactionPlayer first = new FactionPlayer(UUID.randomUUID());
        FactionPlayer second = new FactionPlayer(UUID.randomUUID());
        assertTrue(first.addKill(VICTIM_ONE));
        assertTrue(second.addKill(VICTIM_ONE));
        assertEquals(1, first.getKills());
        assertEquals(1, second.getKills());
    }

    @Test
    public void clanKillCountsOncePerVictim() {
        Faction clan = new Faction(UUID.randomUUID());
        assertTrue(clan.addKill(VICTIM_ONE));
        assertFalse(clan.addKill(VICTIM_ONE));
        assertEquals(1, clan.getKills());
        assertTrue(clan.addKill(VICTIM_TWO));
        assertEquals(2, clan.getKills());
    }

    /**
     * Two threads can both miss {@code contains} before either adds the victim. Simulated here with a set that always
     * answers "not present" to {@code contains} while {@code add} still reports the truth. The old check-then-add code
     * counted the second kill anyway, so this fails until the kill is recorded with the atomic {@code add} result.
     */
    @Test
    public void clanKillIsNotCountedTwiceWhenTheVictimIsAlreadyRecorded() throws Exception {
        Faction clan = new Faction(UUID.randomUUID());
        Field field = Faction.class.getDeclaredField("killedPlayers");
        field.setAccessible(true);
        field.set(clan, new ContainsBlindSet());

        assertTrue(clan.addKill(VICTIM_ONE));
        assertFalse("a victim already recorded must not count again", clan.addKill(VICTIM_ONE));
        assertEquals(1, clan.getKills());
    }

    @Test
    public void deathLowersPowerAndTheClanFloorStopsAtMinusTen() {
        FactionPlayer member = new FactionPlayer(UUID.randomUUID());
        member.setPower(5);
        assertTrue(member.addPower(-2));
        assertEquals(3D, member.getPower(), 0.0001);
        assertTrue(member.addPower(-100));
        assertEquals(-10D, member.getPower(), 0.0001);
        assertFalse("already at the floor, so nothing changes", member.addPower(-1));
    }

    @Test
    public void deathsCountUpPerMember() {
        FactionPlayer member = new FactionPlayer(UUID.randomUUID());
        assertEquals(0, member.getDeaths());
        member.setDeaths(member.getDeaths() + 1);
        member.setDeaths(member.getDeaths() + 1);
        assertEquals(2, member.getDeaths());
    }

    /**
     * Concurrent kills of one clan must each see the count they rose from, so every milestone is announced exactly once.
     * Reading the count outside the clan's lock let two kills both report the same starting count.
     */
    @Test
    public void concurrentClanKillsEachReportADistinctStartingCount() throws Exception {
        Faction clan = new Faction(UUID.randomUUID());
        int threads = 8;
        int killsPerThread = 500;
        java.util.concurrent.ConcurrentLinkedQueue<Integer> before = new java.util.concurrent.ConcurrentLinkedQueue<>();
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        java.util.List<Thread> workers = new java.util.ArrayList<>();
        for (int t = 0; t < threads; t++) {
            Thread worker = new Thread(() -> {
                try {
                    start.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
                for (int i = 0; i < killsPerThread; i++) {
                    java.util.OptionalInt reported = clan.addKillReportingBefore(UUID.randomUUID());
                    if (reported.isPresent()) {
                        before.add(reported.getAsInt());
                    }
                }
            });
            workers.add(worker);
            worker.start();
        }
        start.countDown();
        for (Thread worker : workers) {
            worker.join();
        }
        assertEquals(threads * killsPerThread, clan.getKills());
        assertEquals(threads * killsPerThread, before.size());
        java.util.Set<Integer> distinct = new HashSet<>(before);
        assertEquals("two kills reported the same starting count", before.size(), distinct.size());
    }

    @Test
    public void clanKillReportingBeforeReturnsEmptyForARepeatedVictim() {
        Faction clan = new Faction(UUID.randomUUID());
        clan.setKills(5);
        java.util.OptionalInt first = clan.addKillReportingBefore(VICTIM_ONE);
        assertTrue(first.isPresent());
        assertEquals(5, first.getAsInt());
        assertFalse(clan.addKillReportingBefore(VICTIM_ONE).isPresent());
        assertEquals(6, clan.getKills());
    }

    /** A set whose {@code contains} never sees existing entries, so only the result of {@code add} is reliable. */
    private static final class ContainsBlindSet extends HashSet<UUID> {
        private static final long serialVersionUID = 1L;

        @Override
        public boolean contains(Object value) {
            return false;
        }
    }
}
