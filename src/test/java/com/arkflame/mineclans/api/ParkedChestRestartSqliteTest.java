package com.arkflame.mineclans.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.DatabaseSettings;
import com.arkflame.mineclans.providers.daos.sql.ChestDAO;

/**
 * A held chest page must survive a restart: the held copy is written to the chest_parked table on a real SQLite
 * file, and a fresh process reads it back before the retry runs. Each "restart" closes the provider and opens a new
 * one on the same file.
 */
public class ParkedChestRestartSqliteTest {
    private static final Logger LOGGER = Logger.getLogger("MineClansTest");

    private File dir;
    private DatabaseExecutor executor;
    private DatabaseProvider provider;

    @Before
    public void setUp() {
        dir = new File("target/parked-chest-" + UUID.randomUUID());
        assertTrue(dir.mkdirs());
        executor = new DatabaseExecutor();
        provider = open();
    }

    @After
    public void tearDown() {
        if (provider != null) {
            provider.close();
        }
        executor.shutdown();
        for (File file : dir.listFiles()) {
            file.delete();
        }
        dir.delete();
    }

    private DatabaseProvider open() {
        DatabaseProvider opened = new DatabaseProvider(DatabaseSettings.sqlite(dir, "test.db"), executor, LOGGER);
        assertTrue(opened.isConnected());
        return opened;
    }

    /** A new process: close the old provider, open the same file, and a fresh held set on top of it. */
    private ParkedChestPages restart() {
        provider.close();
        provider = open();
        return new ParkedChestPages(storeOf(provider));
    }

    private static ParkedChestPages.Store storeOf(DatabaseProvider db) {
        return new ParkedChestPages.Store() {
            @Override
            public void save(UUID clan, int page, String data) {
                db.getChestDAO().saveParkedPage(clan, page, data);
            }

            @Override
            public void delete(UUID clan, int page) {
                db.getChestDAO().deleteParkedPage(clan, page);
            }

            @Override
            public List<ParkedChestPages.Stored> loadAll() {
                List<ParkedChestPages.Stored> rows = new ArrayList<>();
                for (ChestDAO.ParkedPage row : db.getChestDAO().loadParkedPages()) {
                    rows.add(new ParkedChestPages.Stored(row.clan, row.page, row.data));
                }
                return rows;
            }
        };
    }

    @Test
    public void heldPageSurvivesARestartAndIsReloadedBeforeTheRetry() throws Exception {
        UUID clan = UUID.randomUUID();
        ParkedChestPages before = new ParkedChestPages(storeOf(provider));
        assertTrue(before.park(new Faction(clan), 2, "page-two-data"));

        ParkedChestPages after = restart();
        assertTrue(after.isEmpty());
        after.loadPersisted();

        List<ParkedChestPages.Entry> held = after.snapshot();
        assertEquals(1, held.size());
        assertEquals(clan, held.get(0).clan);
        assertEquals(2, held.get(0).page);
        assertEquals("page-two-data", held.get(0).data);
        assertTrue(held.get(0).faction == null);
    }

    @Test
    public void successfulRetryAfterRestartRemovesTheStoredRow() throws Exception {
        UUID clan = UUID.randomUUID();
        new ParkedChestPages(storeOf(provider)).park(new Faction(clan), 1, "data");

        ParkedChestPages after = restart();
        after.loadPersisted();
        assertTrue(after.saved(clan, 1, "data"));

        ParkedChestPages third = restart();
        third.loadPersisted();
        assertTrue(third.isEmpty());
        assertTrue(provider.getChestDAO().loadParkedPages().isEmpty());
    }

    @Test
    public void newerHeldCopyKeepsItsRowWhenAnOlderSaveSettles() throws Exception {
        UUID clan = UUID.randomUUID();
        ParkedChestPages parked = new ParkedChestPages(storeOf(provider));
        parked.park(new Faction(clan), 0, "older");
        parked.supersede(clan, 0);
        parked.park(new Faction(clan), 0, "newer");

        // The older write settling must not drop the newer held copy or its row.
        assertFalse(parked.saved(clan, 0, "older"));

        ParkedChestPages after = restart();
        after.loadPersisted();
        assertEquals(1, after.snapshot().size());
        assertEquals("newer", after.snapshot().get(0).data);
    }

    @Test
    public void disbandingTheClanDropsItsHeldPages() throws Exception {
        UUID clan = UUID.randomUUID();
        new ParkedChestPages(storeOf(provider)).park(new Faction(clan), 3, "gone");
        provider.getChestDAO().deleteFactionChest(clan);

        ParkedChestPages after = restart();
        after.loadPersisted();
        assertTrue(after.isEmpty());
    }
}
