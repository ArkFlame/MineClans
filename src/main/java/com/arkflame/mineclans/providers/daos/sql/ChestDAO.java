package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.inventory.Inventory;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;
import com.arkflame.mineclans.utils.InventoryUtil;

public class ChestDAO {
    private final String TABLE_NAME;
    private final String pagesTable;
    private final String parkedTable;

    protected final String CREATE_TABLE_QUERY;
    protected final String INSERT_CHEST_QUERY;
    protected final String SELECT_BY_FACTION_ID_QUERY;
    protected final String DELECT_CHEST_QUERY;
    private final DatabaseProvider provider;

    public ChestDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.TABLE_NAME = MineClans.getSqlTableNames().getChests();
        this.pagesTable = TABLE_NAME + "_pages";
        this.parkedTable = TABLE_NAME + "_parked";
        this.SELECT_BY_FACTION_ID_QUERY = "SELECT chest_contents FROM " + TABLE_NAME + " WHERE faction_id = ?";
        this.DELECT_CHEST_QUERY = "DELETE FROM " + TABLE_NAME + " WHERE faction_id = ?";
        this.CREATE_TABLE_QUERY = "CREATE TABLE IF NOT EXISTS " + TABLE_NAME + " ("
                + "faction_id CHAR(36) NOT NULL PRIMARY KEY, "
                + "chest_contents TEXT"
                + ")";
        this.INSERT_CHEST_QUERY = "INSERT INTO " + TABLE_NAME + " (faction_id, chest_contents) VALUES (?, ?) "
                + provider.getDialect().upsertClause("faction_id", "chest_contents");
    }

    public void createTable() {
        provider.executeUpdateQuery(CREATE_TABLE_QUERY);
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + pagesTable
                + " (faction_id CHAR(36) NOT NULL, page_number INT NOT NULL, chest_contents TEXT,"
                + " PRIMARY KEY (faction_id, page_number))");
    }

    public void saveFactionChest(UUID id, Inventory chestInventory) {
        saveFactionChest(id, InventoryUtil.itemStackArrayToBase64(chestInventory.getContents()));
    }

    public void saveFactionChest(UUID id, String data) {
        provider.executeUpdateQuery(INSERT_CHEST_QUERY, id, data);
    }

    public void savePage(UUID id, int page, String data) {
        if (page == 0) {
            saveFactionChest(id, data);
        } else {
            provider.executeUpdateQuery("INSERT INTO " + pagesTable
                    + " (faction_id, page_number, chest_contents) VALUES (?, ?, ?) "
                    + provider.getDialect().upsertClause("faction_id, page_number", "chest_contents"), id, page, data);
        }
    }

    public Map<Integer, String> loadPages(UUID id) {
        Map<Integer, String> pages = new HashMap<>();
        provider.executeSelectQuery(SELECT_BY_FACTION_ID_QUERY, new ResultSetProcessor() {
            @Override
            public void run(ResultSet rows) throws SQLException {
                if (rows.next()) pages.put(0, rows.getString(1));
            }
        }, id);
        provider.executeSelectQuery("SELECT page_number, chest_contents FROM " + pagesTable + " WHERE faction_id = ?",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        while (rows.next()) pages.put(rows.getInt(1), rows.getString(2));
                    }
                }, id);
        return pages;
    }

    public void deleteFactionChest(UUID id) {
        provider.executeUpdateQuery(DELECT_CHEST_QUERY, id);
        provider.executeUpdateQuery("DELETE FROM " + pagesTable + " WHERE faction_id = ?", id);
        provider.executeUpdateQuery("DELETE FROM " + parkedTable + " WHERE faction_id = ?", id);
    }

    /** Creates the table that keeps chest pages whose save failed, so a restart does not lose them. */
    public void createParkedTable() {
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + parkedTable
                + " (faction_id CHAR(36) NOT NULL, page_number INT NOT NULL, chest_contents TEXT,"
                + " PRIMARY KEY (faction_id, page_number))");
    }

    /** Writes a held page. A later park of the same clan and page replaces the row. */
    public void saveParkedPage(UUID id, int page, String data) {
        provider.executeUpdateQuery("INSERT INTO " + parkedTable
                + " (faction_id, page_number, chest_contents) VALUES (?, ?, ?) "
                + provider.getDialect().upsertClause("faction_id, page_number", "chest_contents"), id, page, data);
    }

    /** Removes a held page once it has been saved or its clan is gone. */
    public void deleteParkedPage(UUID id, int page) {
        provider.executeUpdateQuery("DELETE FROM " + parkedTable + " WHERE faction_id = ? AND page_number = ?",
                id, page);
    }

    /** Every held page that survived the last shutdown, in no particular order. */
    public List<ParkedPage> loadParkedPages() {
        List<ParkedPage> pages = new ArrayList<>();
        provider.executeSelectQuery("SELECT faction_id, page_number, chest_contents FROM " + parkedTable,
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        while (rows.next()) {
                            pages.add(new ParkedPage(UUID.fromString(rows.getString(1)), rows.getInt(2),
                                    rows.getString(3)));
                        }
                    }
                });
        return pages;
    }

    /** One held chest page as stored in the parked table. */
    public static final class ParkedPage {
        public final UUID clan;
        public final int page;
        public final String data;

        public ParkedPage(UUID clan, int page, String data) {
            this.clan = clan;
            this.page = page;
            this.data = data;
        }
    }

    public void deleteChest(UUID id) {
        deleteFactionChest(id);
    }
}
