package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.DatabaseSettings;
import com.arkflame.mineclans.providers.daos.sql.PlayerLoginStreakDAO;

/**
 * Two joins of the same player on the same day (a proxy double join) must reward once. The DAO's read waits on a
 * barrier so every thread reads the stored row before any of them writes it, which is the interleaving that
 * double-counted before the claim was made atomic.
 */
public class LoginStreakClaimRaceTest {
    private static final Logger LOGGER = Logger.getLogger("LoginStreakClaimRaceTest");
    private static final int THREADS = 8;
    private static final ZoneId UTC = ZoneId.of("UTC");

    private File dir;
    private DatabaseExecutor executor;
    private DatabaseProvider provider;

    @Before
    public void openDatabase() {
        dir = new File("target/login-streak-race-test-" + UUID.randomUUID());
        assertTrue(dir.mkdirs());
        executor = new DatabaseExecutor();
        provider = new DatabaseProvider(DatabaseSettings.sqlite(dir, "test.db"), executor, LOGGER);
        assertTrue(provider.isConnected());
    }

    @After
    public void closeDatabase() {
        if (provider != null) {
            provider.close();
        }
        if (executor != null) {
            executor.shutdown();
        }
        deleteRecursively(dir);
    }

    @Test
    public void eightSimultaneousJoinsOfOnePlayerRewardOnce() throws Exception {
        final UUID player = UUID.randomUUID();
        final long now = System.currentTimeMillis();
        final CyclicBarrier readsTogether = new CyclicBarrier(THREADS);
        final PlayerLoginStreakDAO dao = new PlayerLoginStreakDAO(provider) {
            @Override
            public Row find(UUID playerId) {
                Row row = super.find(playerId);
                try {
                    readsTogether.await(2, TimeUnit.SECONDS);
                } catch (Exception waitedTooLong) {
                    // A lock that serialises the joins breaks the barrier after the timeout; that is expected.
                }
                return row;
            }
        };

        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            List<Future<LoginStreakRules.Step>> results = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                results.add(pool.submit(new Callable<LoginStreakRules.Step>() {
                    @Override
                    public LoginStreakRules.Step call() {
                        return LoginStreakService.claimOn(dao, player, now, UTC, 30);
                    }
                }));
            }
            int rewarded = 0;
            for (Future<LoginStreakRules.Step> result : results) {
                if (result.get(30, TimeUnit.SECONDS) != null) {
                    rewarded++;
                }
            }
            assertEquals("one join of the day may be rewarded", 1, rewarded);
        } finally {
            pool.shutdownNow();
        }
        assertEquals(1, new PlayerLoginStreakDAO(provider).find(player).streak);
    }

    @Test
    public void secondJoinTheSameDayIsNotRewarded() {
        UUID player = UUID.randomUUID();
        long now = System.currentTimeMillis();
        PlayerLoginStreakDAO dao = new PlayerLoginStreakDAO(provider);
        assertTrue(LoginStreakService.claimOn(dao, player, now, UTC, 30) != null);
        assertNull(LoginStreakService.claimOn(dao, player, now, UTC, 30));
    }

    private static void deleteRecursively(File file) {
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        file.delete();
    }
}
