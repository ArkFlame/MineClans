package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.MigrationSequenceTest.FakeDb;
import com.arkflame.mineclans.providers.MigrationSequenceTest.FakeProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.Test;

/**
 * An earlier, non-atomic run of the MySQL key migration could leave players or invites missing, with its data in a
 * leftover backup or shadow table. The repair renames that copy back before the migrations run.
 */
public class MissingTableRepairTest {

    private static final class Capture extends Handler {
        final List<LogRecord> records = new ArrayList<>();

        @Override
        public void publish(LogRecord record) {
            records.add(record);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    }

    private static Logger quietLogger(String name, Capture capture) {
        Logger logger = Logger.getLogger(name);
        logger.setUseParentHandlers(false);
        logger.addHandler(capture);
        return logger;
    }

    private static String players() {
        return MineClans.getSqlTableNames().getPlayers();
    }

    private static String playersShadow() {
        return players() + "__mc_migrate_20260614";
    }

    private static String playersBackup() {
        return players() + "__mc_backup_20260614";
    }

    private static String invites() {
        return MineClans.getSqlTableNames().getInvited();
    }

    private static DatabaseMigrationRunner runner(FakeProvider provider, Logger logger) {
        return new DatabaseMigrationRunner(provider, logger);
    }

    @Test
    public void missingPlayersWithLeftoverShadowIsRenamedBackAndLogged() throws Exception {
        FakeDb db = new FakeDb();
        db.tables.put(playersShadow(), new FakeDb.Table("CHAR", 3));
        Capture capture = new Capture();
        Logger logger = quietLogger("repair-players-shadow", capture);

        runner(new FakeProvider(db), logger).repairMissingKeyedTables();

        assertEquals(3, db.tables.get(players()).rows);
        assertEquals("CHAR", db.tables.get(players()).playerIdType);
        assertFalse(db.tables.containsKey(playersShadow()));
        assertEquals(1, db.count("RENAME TABLE " + playersShadow() + " TO " + players()));
        assertSevere(capture, "players");
    }

    @Test
    public void missingPlayersWithOnlyTheOriginalBackupIsRestoredBeforeTheKeyMigrationRuns() throws Exception {
        FakeDb db = new FakeDb();
        db.tables.put(playersBackup(), new FakeDb.Table("TEXT", 5));
        Capture capture = new Capture();
        FakeProvider provider = new FakeProvider(db);

        runner(provider, quietLogger("repair-players-backup", capture)).repairMissingKeyedTables();

        assertEquals("TEXT", db.tables.get(players()).playerIdType);
        assertEquals(5, db.tables.get(players()).rows);
        assertFalse(db.tables.containsKey(playersBackup()));
        assertSevere(capture, "players");

        // The restored table still has the old key, so the key migration converts it on the same start.
        DatabaseMigrationRunner.Step step = null;
        for (DatabaseMigrationRunner.Step candidate : runner(provider, quietLogger("repair-players-next",
                new Capture())).steps()) {
            if (candidate.id.equals("2026_06_14_players_uuid_key_v2")) {
                step = candidate;
            }
        }
        step.body.run();
        assertEquals("CHAR", db.tables.get(players()).playerIdType);
        assertEquals(5, db.tables.get(players()).rows);
    }

    @Test
    public void backupIsPreferredOverShadowWhenBothAreLeft() throws Exception {
        FakeDb db = new FakeDb();
        db.tables.put(playersBackup(), new FakeDb.Table("TEXT", 5));
        db.tables.put(playersShadow(), new FakeDb.Table("CHAR", 5));

        runner(new FakeProvider(db), quietLogger("repair-both", new Capture())).repairMissingKeyedTables();

        assertEquals("TEXT", db.tables.get(players()).playerIdType);
        assertTrue("the leftover shadow is left for the rebuild to drop", db.tables.containsKey(playersShadow()));
    }

    @Test
    public void missingInvitesWithLeftoverShadowIsRenamedBack() throws Exception {
        FakeDb db = new FakeDb();
        db.tables.put(invites() + "__mc_migrate_20260614", new FakeDb.Table("CHAR", 2));
        Capture capture = new Capture();

        runner(new FakeProvider(db), quietLogger("repair-invites", capture)).repairMissingKeyedTables();

        assertEquals(2, db.tables.get(invites()).rows);
        assertFalse(db.tables.containsKey(invites() + "__mc_migrate_20260614"));
        assertSevere(capture, "invites");
    }

    @Test
    public void existingTableIsLeftAloneEvenWhenLeftoversExist() throws Exception {
        FakeDb db = new FakeDb();
        db.tables.put(players(), new FakeDb.Table("CHAR", 7));
        db.tables.put(playersShadow(), new FakeDb.Table("CHAR", 1));
        Capture capture = new Capture();

        runner(new FakeProvider(db), quietLogger("repair-present", capture)).repairMissingKeyedTables();

        assertEquals(7, db.tables.get(players()).rows);
        assertEquals(0, db.count("RENAME TABLE "));
        assertTrue(capture.records.isEmpty());
    }

    @Test
    public void nothingLeftMeansNothingToRestoreAndNoLog() throws Exception {
        FakeDb db = new FakeDb();
        Capture capture = new Capture();

        runner(new FakeProvider(db), quietLogger("repair-nothing", capture)).repairMissingKeyedTables();

        assertFalse(db.tables.containsKey(players()));
        assertEquals(0, db.count("RENAME TABLE "));
        assertTrue(capture.records.isEmpty());
    }

    @Test
    public void failedRestoreStopsTheMigrationsSoNoEmptyTableIsCreated() {
        FakeDb db = new FakeDb();
        db.tables.put(playersBackup(), new FakeDb.Table("TEXT", 5));
        db.failOn = "RENAME TABLE";
        Capture capture = new Capture();

        runner(new FakeProvider(db), quietLogger("repair-fail", capture)).runMigrations();

        assertEquals(0, db.count("CREATE TABLE " + players() + " "));
        assertTrue(db.tables.containsKey(playersBackup()));
        assertSevere(capture, "repair");
    }

    private static void assertSevere(Capture capture, String mentions) {
        for (LogRecord record : capture.records) {
            if (record.getLevel() == Level.SEVERE && record.getMessage().contains(mentions)) {
                return;
            }
        }
        throw new AssertionError("expected a SEVERE log mentioning " + mentions + " but saw " + capture.records.size()
                + " records");
    }
}
