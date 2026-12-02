package com.arkflame.mineclans.providers.daos.sql;

import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;
import com.arkflame.mineclans.utils.InventoryUtil;

public class ChestDAO {
    private static final String TABLE_NAME = "mineclans_chests";

    protected final String CREATE_TABLE_QUERY;
    protected final String INSERT_CHEST_QUERY;
    protected final String SELECT_BY_FACTION_ID_QUERY = "SELECT chest_contents FROM " + TABLE_NAME + " WHERE faction_id = ?";
    protected final String DELECT_CHEST_QUERY = "DELETE FROM " + TABLE_NAME + " WHERE faction_id = ?";
    private final DatabaseProvider provider;

    public ChestDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.CREATE_TABLE_QUERY = "CREATE TABLE IF NOT EXISTS " + TABLE_NAME + " ("
                + "faction_id CHAR(36) NOT NULL PRIMARY KEY, "
                + "chest_contents TEXT"
                + ")";
        this.INSERT_CHEST_QUERY = "INSERT INTO " + TABLE_NAME + " (faction_id, chest_contents) VALUES (?, ?) "
                + provider.getDialect().upsertClause("faction_id", "chest_contents");
    }

    public void createTable() {
        provider.executeUpdateQuery(CREATE_TABLE_QUERY);
    }

    public void saveFactionChest(UUID id, Inventory chestInventory) {
        saveFactionChest(id, InventoryUtil.itemStackArrayToBase64(chestInventory.getContents()));
    }

    public void saveFactionChest(UUID id, String data) {
        provider.executeUpdateQuery(INSERT_CHEST_QUERY, id, data);
    }

    public Inventory loadFactionChest(Faction faction) {
        if (Bukkit.getServer() == null) {
            return null;
        }
        Inventory inventory = Bukkit.createInventory(faction, 27, "Faction Chest");
        provider.executeSelectQuery(SELECT_BY_FACTION_ID_QUERY,
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet resultSet) throws SQLException {
                        if (resultSet != null && resultSet.next()) {
                            String data = resultSet.getString("chest_contents");
                            if (data != null && !data.isEmpty()) {
                                try {
                                    ItemStack[] items = InventoryUtil.itemStackArrayFromBase64(data);
                                    inventory.setContents(items);
                                } catch (IOException e) {
                                    e.printStackTrace();
                                }
                            }
                        }
                    }
                }, faction.getId());
        return inventory;
    }

    public void deleteFactionChest(UUID id) {
        provider.executeUpdateQuery(DELECT_CHEST_QUERY, id);
    }

    public void deleteChest(UUID id) {
        deleteFactionChest(id);
    }
}
