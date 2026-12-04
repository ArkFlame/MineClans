package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.AfterClass;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import com.arkflame.mineclans.providers.daos.sql.ClaimTrustDAO;

/** Claim trust rows on a real SQLite database: persistence across reopen, purge by clan, cleanup by player. */
public class ClaimTrustDAOTest {
    private static final Logger LOGGER = Logger.getLogger("ClaimTrustDAOTest");
    private static DatabaseExecutor executor;

    private File dir;
    private DatabaseProvider provider;

    private final UUID clan = UUID.randomUUID();
    private final UUID otherClan = UUID.randomUUID();
    private final UUID alpha = UUID.randomUUID();
    private final UUID beta = UUID.randomUUID();

    @BeforeClass
    public static void startExecutor() {
        executor = new DatabaseExecutor();
    }

    @AfterClass
    public static void stopExecutor() {
        if (executor != null) {
            executor.shutdown();
        }
    }

    @Before
    public void openFreshDatabase() {
        dir = new File("target/claim-trust-test-" + UUID.randomUUID());
        assertTrue(dir.mkdirs());
        provider = new DatabaseProvider(DatabaseSettings.sqlite(dir, "test.db"), executor, LOGGER);
        assertTrue(provider.isConnected());
    }

    @After
    public void closeAndDelete() {
        if (provider != null) {
            provider.close();
        }
        deleteRecursively(dir);
    }

    @Test
    public void migrationCreatesTableAndRowsSurviveReopen() {
        ClaimTrustDAO dao = provider.getClaimTrustDAO();
        dao.add(clan, alpha);
        dao.add(clan, beta);
        dao.add(otherClan, alpha);
        provider.close();

        provider = new DatabaseProvider(DatabaseSettings.sqlite(dir, "test.db"), executor, LOGGER);
        dao = provider.getClaimTrustDAO();
        assertEquals(new HashSet<>(Arrays.asList(alpha, beta)), dao.trustedBy(clan));
        assertEquals(new HashSet<>(Arrays.asList(alpha)), dao.trustedBy(otherClan));
    }

    @Test
    public void removeDeletesOnlyTheNamedPair() {
        ClaimTrustDAO dao = provider.getClaimTrustDAO();
        dao.add(clan, alpha);
        dao.add(otherClan, alpha);
        assertEquals(1, dao.remove(clan, alpha));
        assertEquals(0, dao.remove(clan, alpha));
        assertEquals(new HashSet<UUID>(), dao.trustedBy(clan));
        assertEquals(new HashSet<>(Arrays.asList(alpha)), dao.trustedBy(otherClan));
    }

    @Test
    public void deleteByClanClearsOnlyThatClan() {
        ClaimTrustDAO dao = provider.getClaimTrustDAO();
        dao.add(clan, alpha);
        dao.add(clan, beta);
        dao.add(otherClan, alpha);
        dao.deleteByClan(clan);
        assertEquals(new HashSet<UUID>(), dao.trustedBy(clan));
        assertEquals(new HashSet<>(Arrays.asList(alpha)), dao.trustedBy(otherClan));
    }

    @Test
    public void deleteByPlayerClearsEveryClanForThatPlayer() {
        ClaimTrustDAO dao = provider.getClaimTrustDAO();
        dao.add(clan, alpha);
        dao.add(otherClan, alpha);
        dao.add(clan, beta);
        dao.deleteByPlayer(alpha);
        Set<UUID> remaining = dao.trustedBy(clan);
        assertEquals(new HashSet<>(Arrays.asList(beta)), remaining);
        assertEquals(new HashSet<UUID>(), dao.trustedBy(otherClan));
    }

    private static void deleteRecursively(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteRecursively(child);
            }
        }
        file.delete();
    }
}
