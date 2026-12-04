package com.arkflame.mineclans.providers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.arkflame.mineclans.providers.daos.sql.ClanAchievementDAO;

/**
 * The grant insert must not swallow real errors. MySQL's INSERT IGNORE turns truncation and foreign-key failures into
 * "already granted"; only the duplicate-key error (1062) may mean that.
 */
public class ClanAchievementInsertSqlTest {

    @Test
    public void mysqlInsertDoesNotIgnoreErrors() {
        assertEquals("INSERT INTO ", ClanAchievementDAO.insertVerb(false));
    }

    @Test
    public void sqliteKeepsInsertOrIgnore() {
        assertEquals("INSERT OR IGNORE INTO ", ClanAchievementDAO.insertVerb(true));
    }

    @Test
    public void onlyTheDuplicateKeyErrorMeansAlreadyGranted() {
        assertTrue(ClanAchievementDAO.isDuplicateKey(false, 1062));
        assertFalse(ClanAchievementDAO.isDuplicateKey(false, 1265));
        assertFalse(ClanAchievementDAO.isDuplicateKey(false, 1452));
        assertFalse(ClanAchievementDAO.isDuplicateKey(false, 1406));
    }
}
