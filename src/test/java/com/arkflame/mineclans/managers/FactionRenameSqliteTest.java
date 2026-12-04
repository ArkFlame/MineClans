package com.arkflame.mineclans.managers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.DatabaseSettings;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

/**
 * Clan rename on a real SQLite database. The rename itself is {@link FactionManager#updateFactionName} (the in-memory
 * half) followed by the row write that {@code saveFactionToDatabase} performs. That wrapper reads the plugin singleton
 * for tombstones and scores, which a unit test cannot build, so the test makes the same {@code insertOrUpdateFaction}
 * call directly and reads the row back with the same name lookup the server uses.
 */
public class FactionRenameSqliteTest {
    private static final Logger LOGGER = Logger.getLogger("FactionRenameSqliteTest");

    private final DatabaseExecutor executor = new DatabaseExecutor();
    private final FactionManager factionManager = new FactionManager(executor, () -> false);

    private File dir;
    private DatabaseProvider provider;

    @Before
    public void openDatabase() throws Exception {
        File base = new File("target");
        base.mkdirs();
        dir = Files.createTempDirectory(base.toPath(), "rename-").toFile();
        provider = new DatabaseProvider(DatabaseSettings.sqlite(dir, "rename.db"), executor, LOGGER);
    }

    @After
    public void closeDatabase() {
        provider.close();
        executor.shutdown();
        File[] files = dir.listFiles();
        if (files != null) {
            for (File file : files) {
                file.delete();
            }
        }
        dir.delete();
    }

    /** Creates a clan row and keeps it in the manager's cache, as a loaded clan would be. */
    private Faction persistClan(String name) {
        Faction clan = new Faction(UUID.randomUUID(), UUID.randomUUID(), name, name);
        factionManager.cache(clan);
        provider.getFactionDAO().insertOrUpdateFaction(clan);
        return clan;
    }

    private Faction reload(UUID id) {
        Faction loaded = new Faction(id);
        assertTrue("row for " + id + " must exist", provider.getFactionDAO().getFactionById(id, loaded));
        return loaded;
    }

    private boolean rowExistsForName(String name) {
        return provider.getFactionDAO().getFactionByName(name, new Faction(UUID.randomUUID()));
    }

    @Test
    public void caseOnlyRenameIsWrittenAndReloadsWithTheNewCase() {
        Faction clan = persistClan("clan");

        assertTrue("a clan may change the case of its own name",
                factionManager.updateFactionName(clan.getId(), "CLAN"));
        provider.getFactionDAO().insertOrUpdateFaction(clan);

        // The lookup name is always lower case; the typed case lives in the display name that the row stores.
        assertEquals("CLAN", reload(clan.getId()).getDisplayName());
        Faction byName = new Faction(UUID.randomUUID());
        assertTrue(provider.getFactionDAO().getFactionByName("clan", byName));
        assertEquals("the case-insensitive lookup still finds the same clan", clan.getId(), byName.getId());
        assertEquals("CLAN", byName.getDisplayName());
    }

    @Test
    public void renameToAnotherClansNameInAnyCaseIsRefusedAndNothingIsWritten() {
        Faction rival = persistClan("Rival");
        Faction clan = persistClan("clan");

        assertFalse("another clan's name blocks the rename even in different case",
                factionManager.updateFactionName(clan.getId(), "rIVAL"));

        assertEquals("the refused clan keeps its row", "clan", reload(clan.getId()).getDisplayName());
        assertEquals("the other clan is untouched", "Rival", reload(rival.getId()).getDisplayName());
        assertEquals("the refused name must not create a row", 1,
                countRowsNamed("rival"));
    }

    @Test
    public void renamePersistsAndTheOldNameNoLongerResolves() {
        Faction clan = persistClan("alpha");

        assertTrue(factionManager.updateFactionName(clan.getId(), "Beta"));
        provider.getFactionDAO().insertOrUpdateFaction(clan);

        assertEquals("Beta", reload(clan.getId()).getDisplayName());
        assertTrue("the new name resolves", rowExistsForName("beta"));
        assertFalse("the old name no longer resolves", rowExistsForName("alpha"));

        Faction reloaded = new Faction(UUID.randomUUID());
        assertTrue(provider.getFactionDAO().getFactionByName("BETA", reloaded));
        assertNotNull(reloaded.getId());
        assertEquals(clan.getId(), reloaded.getId());
    }

    private int countRowsNamed(String name) {
        final int[] total = { 0 };
        String table = MineClans.getSqlTableNames().getFactions();
        provider.executeSelectQuery("SELECT COUNT(*) FROM " + table + " WHERE LOWER(name) = LOWER(?)",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        if (rows.next()) {
                            total[0] = rows.getInt(1);
                        }
                    }
                }, name);
        return total[0];
    }
}
