package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;
import com.arkflame.mineclans.utils.LocationData;
import com.arkflame.mineclans.utils.LocationUtil;

public class FactionDAO {
    final String TABLE_NAME;
    private final String featureTable;

    protected final String CREATE_FACTIONS_TABLE_QUERY;

    protected final String DELETE_FACTION_BY_NAME_QUERY;

    protected final String UPSERT_FACTION_QUERY;

    protected final String DELETE_FACTION_BY_ID_QUERY;

    protected final String UPDATE_OWNER_QUERY;

    protected final String SELECT_FACTION_BY_ID_QUERY;

    protected final String SELECT_FACTION_BY_NAME_QUERY;

    private final DatabaseProvider provider;

    public FactionDAO(DatabaseProvider provider) {
        this.provider = provider;
        this.TABLE_NAME = MineClans.getSqlTableNames().getFactions();
        this.featureTable = TABLE_NAME + "_features";
        this.DELETE_FACTION_BY_NAME_QUERY = "DELETE FROM " + TABLE_NAME + " WHERE name = ?";
        this.DELETE_FACTION_BY_ID_QUERY = "DELETE FROM " + TABLE_NAME + " WHERE faction_id = ?";
        this.UPDATE_OWNER_QUERY = "UPDATE " + TABLE_NAME + " SET owner_id = ? WHERE faction_id = ?";
        this.SELECT_FACTION_BY_ID_QUERY = "SELECT faction_id, name, owner_id, display_name, home, balance, kills, events_won, friendly_fire, open, creation_date, announcement, discord "
                + "FROM " + TABLE_NAME + " WHERE faction_id = ?";
        this.SELECT_FACTION_BY_NAME_QUERY = "SELECT faction_id, name, owner_id, display_name, home, balance, kills, events_won, friendly_fire, open, creation_date, announcement, discord "
                + "FROM " + TABLE_NAME + " WHERE LOWER(name) = LOWER(?)";
        this.CREATE_FACTIONS_TABLE_QUERY = "CREATE TABLE IF NOT EXISTS " + TABLE_NAME + " (" +
                "faction_id CHAR(36) PRIMARY KEY," +
                "owner_id CHAR(36) NOT NULL," +
                "display_name VARCHAR(64) NOT NULL," +
                "home VARCHAR(255)," +
                "name VARCHAR(16) UNIQUE," +
                "balance DOUBLE," +
                "kills INT," +
                "events_won INT," +
                "friendly_fire BOOLEAN," +
                "open BOOLEAN," +
                "creation_date " + provider.getDialect().timestampType() + "," +
                "announcement TEXT," +
                "discord VARCHAR(255))";
        this.UPSERT_FACTION_QUERY = "INSERT INTO " + TABLE_NAME + " (" +
                "faction_id, owner_id, display_name, home, name, balance, kills, events_won, friendly_fire, open, creation_date, announcement, discord) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) " +
                provider.getDialect().upsertClause("faction_id",
                        "owner_id", "display_name", "home", "name", "balance", "kills", "events_won",
                        "friendly_fire", "open", "creation_date", "announcement", "discord");
    }

    public void createTable() {
        provider.executeUpdateQuery(CREATE_FACTIONS_TABLE_QUERY);
    }

    public void createFeatureTable() {
        provider.executeUpdateQuery("CREATE TABLE IF NOT EXISTS " + featureTable +
                " (faction_id CHAR(36) NOT NULL, feature VARCHAR(24) NOT NULL," +
                " setting_key VARCHAR(64) NOT NULL, setting_value TEXT NOT NULL," +
                " PRIMARY KEY (faction_id, feature, setting_key))");
    }

    public Map<String, String> getFeatures(UUID faction, String feature) {
        Map<String, String> settings = new LinkedHashMap<>();
        provider.executeSelectQuery("SELECT setting_key, setting_value FROM " + featureTable +
                " WHERE faction_id = ? AND feature = ? ORDER BY setting_key", new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        while (rows.next()) {
                            settings.put(rows.getString(1), rows.getString(2));
                        }
                    }
                }, faction, feature);
        return settings;
    }

    public void loadFeatures(String feature, java.util.function.BiConsumer<UUID, String> consumer) {
        provider.executeSelectQuery("SELECT faction_id, setting_key FROM " + featureTable +
                " WHERE feature = ?", new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        while (rows.next()) {
                            consumer.accept(UUID.fromString(rows.getString(1)), rows.getString(2));
                        }
                    }
                }, feature);
    }

    public void loadFeatureValues(String feature,
            java.util.function.BiConsumer<UUID, Map.Entry<String, String>> consumer) {
        provider.executeSelectQuery("SELECT faction_id, setting_key, setting_value FROM " + featureTable +
                " WHERE feature = ?", new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        while (rows.next()) {
                            consumer.accept(UUID.fromString(rows.getString(1)),
                                    new java.util.AbstractMap.SimpleImmutableEntry<>(
                                            rows.getString(2), rows.getString(3)));
                        }
                    }
                }, feature);
    }

    public boolean setFeature(UUID faction, String feature, String key, String value) {
        if (value == null) {
            return provider.executeUpdateQuery("DELETE FROM " + featureTable +
                    " WHERE faction_id = ? AND feature = ? AND setting_key = ?", faction, feature, key) > 0;
        }
        return provider.executeUpdateQuery("INSERT INTO " + featureTable +
                " (faction_id, feature, setting_key, setting_value) SELECT faction_id, ?, ?, ? FROM " + TABLE_NAME +
                " WHERE faction_id = ? " +
                provider.getDialect().upsertClause("faction_id, feature, setting_key", "setting_value"),
                feature, key, value, faction) > 0;
    }

    /** Removes one key of {@code feature} from every clan; true when at least one row was removed. */
    public boolean clearFeatureKeyEverywhere(String feature, String key) {
        return provider.executeUpdateQuery("DELETE FROM " + featureTable +
                " WHERE feature = ? AND setting_key = ?", feature, key) > 0;
    }

    public void clearFeature(UUID faction, String feature) {
        provider.executeUpdateQuery("DELETE FROM " + featureTable +
                " WHERE faction_id = ? AND feature = ?", faction, feature);
    }

    public void removeFactionByName(String name) {
        provider.executeUpdateQuery(DELETE_FACTION_BY_NAME_QUERY, name);
    }

    public void insertOrUpdateFaction(Faction faction) {
        provider.executeUpdateQuery(UPSERT_FACTION_QUERY,
                faction.getId(),
                faction.getOwner(),
                faction.getDisplayName(),
                faction.getHomeString(),
                faction.getName(),
                faction.getBalance(),
                faction.getKills(),
                faction.getEventsWon(),
                faction.isFriendlyFire(),
                faction.isOpen(),
                faction.getCreationDate(),
                faction.getAnnouncement(),
                faction.getDiscord());
    }

    public void removeFaction(UUID factionId) {
        provider.executeUpdateQuery(DELETE_FACTION_BY_ID_QUERY, factionId);
        provider.executeUpdateQuery("DELETE FROM " + featureTable + " WHERE faction_id = ?", factionId);
    }

    /** Reads the stored balance of every clan, cached or not. Runs on the database executor. */
    public void loadBalances(java.util.function.BiConsumer<UUID, Double> consumer) {
        provider.executeSelectQuery("SELECT faction_id, balance FROM " + TABLE_NAME, new ResultSetProcessor() {
            @Override
            public void run(ResultSet rows) throws SQLException {
                while (rows.next()) {
                    consumer.accept(UUID.fromString(rows.getString(1)), rows.getDouble(2));
                }
            }
        });
    }

    /**
     * Stored balance of one clan, read from the database rather than the cache. Returns 0 when the clan has
     * no row. Use it for any money decision: the cached copy can lag a deposit or a withdrawal.
     */
    public double loadBalance(UUID factionId) {
        final double[] balance = { 0.0 };
        provider.executeSelectQuery("SELECT balance FROM " + TABLE_NAME + " WHERE faction_id = ?",
                new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        if (rows.next()) {
                            balance[0] = rows.getDouble(1);
                        }
                    }
                }, factionId.toString());
        return balance[0];
    }

    /** One setting of one clan, or null. A keyed read, so a single player's row is fetched, not the whole feature. */
    public String getFeatureValue(UUID faction, String feature, String key) {
        final String[] value = { null };
        provider.executeSelectQuery("SELECT setting_value FROM " + featureTable
                + " WHERE faction_id = ? AND feature = ? AND setting_key = ?", new ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        if (rows.next()) {
                            value[0] = rows.getString(1);
                        }
                    }
                }, faction, feature, key);
        return value[0];
    }

    /** Atomic increment, so a deposit that lands between a read and this write is never overwritten. */
    public void addToBalance(UUID factionId, double delta) {
        provider.executeUpdateQuery("UPDATE " + TABLE_NAME + " SET balance = balance + ? WHERE faction_id = ?",
                delta, factionId.toString());
    }

    /**
     * Atomic debit: takes {@code amount} only when the bank holds at least that much, in one
     * statement, so a concurrent withdrawal can never drive the balance negative. Returns true when debited.
     */
    public boolean debitIfEnough(UUID factionId, double amount) {
        return provider.executeUpdateQuery("UPDATE " + TABLE_NAME + " SET balance = balance - ?"
                + " WHERE faction_id = ? AND balance >= ?", amount, factionId.toString(), amount) > 0;
    }

    public void updateBalance(UUID factionId, double balance) {
        provider.executeUpdateQuery("UPDATE " + TABLE_NAME + " SET balance = ? WHERE faction_id = ?",
                balance, factionId.toString());
    }

    public void clearHome(UUID factionId) {
        provider.executeUpdateQuery("UPDATE " + TABLE_NAME + " SET home = NULL WHERE faction_id = ?",
                factionId.toString());
    }

    public void updateOwner(UUID factionId, UUID newOwnerId) {
        provider.executeUpdateQuery(UPDATE_OWNER_QUERY, newOwnerId.toString(), factionId.toString());
    }

    /** Deletes every row of the clan. Delegates to {@link com.arkflame.mineclans.providers.ClanDataPurge}. */
    public void disbandFaction(Faction faction) {
        com.arkflame.mineclans.providers.ClanDataPurge.purge(provider, faction.getId());
    }

    String lockOwner(java.sql.Connection connection, UUID factionId) {
        provider.executeUpdate(connection, "lock faction",
                "UPDATE " + TABLE_NAME + " SET owner_id = owner_id WHERE faction_id = ?", factionId);
        return provider.executeQuery(connection, "read faction owner",
                "SELECT owner_id FROM " + TABLE_NAME + " WHERE faction_id = ?",
                rows -> rows.next() ? rows.getString(1) : null, factionId);
    }

    private boolean extractFactionFromResultSet(ResultSet resultSet, Faction faction) throws SQLException {
        if (resultSet.next()) {
            UUID id = UUID.fromString(resultSet.getString("faction_id"));
            UUID ownerId = UUID.fromString(resultSet.getString("owner_id"));
            String displayName = resultSet.getString("display_name");
            LocationData home = LocationUtil.parseLocationData(resultSet.getString("home"));
            double balance = resultSet.getDouble("balance");
            int kills = resultSet.getInt("kills");
            boolean friendlyFire = resultSet.getBoolean("friendly_fire");
            String name = resultSet.getString("name");
            int eventsWon = resultSet.getInt("events_won");

            boolean open = resultSet.getBoolean("open");
            Timestamp creationDate = resultSet.getTimestamp("creation_date");
            String announcement = resultSet.getString("announcement");
            String discord = resultSet.getString("discord");

            faction.setup(id, ownerId, name, displayName);
            faction.setHome(home);
            faction.setBalance(balance);
            faction.setFriendlyFire(friendlyFire);
            faction.setOpen(open);
            faction.setCreationDate(creationDate);
            faction.setAnnouncement(announcement);
            faction.setDiscord(discord);

            faction.setMembers(provider.getMemberDAO().getMembers(id));
            faction.setInvitations(provider.getInvitedDAO().getActiveInvites(id));
            faction.setRelations(provider.getRelationsDAO().getRelationsByFactionId(id));
            faction.setRanks(provider.getRanksDAO().getAllRanks());

            provider.getChestDAO().loadPages(id).forEach(faction::setChestPage);
            faction.mergeUpgradeLevels(provider.getUpgradeDAO().load(id));

            faction.setKills(kills);

            faction.setEventsWon(eventsWon);

            faction.updatePower();
            return true;
        }
        return false;
    }

    public boolean getFactionById(UUID factionId, Faction faction) {
        final AtomicBoolean extracted = new AtomicBoolean(false);
        provider.executeSelectQuery(SELECT_FACTION_BY_ID_QUERY, new ResultSetProcessor() {
            public void run(ResultSet resultSet) throws SQLException {
                extracted.set(extractFactionFromResultSet(resultSet, faction));
            };
        }, factionId.toString());
        return extracted.get();
    }

    /**
     * Renames the clan's row on the database lane. Returns false when another clan already holds the name, ignoring
     * case. The name column is UNIQUE, so a clash that slips past the check (another server) also returns false rather
     * than throwing. Any other failure is thrown. Callers must not run this on the server thread.
     */
    public boolean renameFaction(UUID factionId, String newName) {
        String id = factionId.toString();
        final AtomicBoolean taken = new AtomicBoolean(false);
        provider.executeSelectQuery("SELECT faction_id FROM " + TABLE_NAME
                + " WHERE LOWER(name) = LOWER(?) AND faction_id <> ?", new com.arkflame.mineclans.providers.processors.ResultSetProcessor() {
                    @Override
                    public void run(ResultSet rows) throws SQLException {
                        taken.set(rows.next());
                    }
                }, newName, id);
        if (taken.get()) {
            return false;
        }
        try {
            return provider.executeUpdateQuery("UPDATE " + TABLE_NAME + " SET name = ? WHERE faction_id = ?",
                    newName, id) > 0;
        } catch (com.arkflame.mineclans.providers.DatabaseException e) {
            Throwable cause = e.getCause();
            if (cause instanceof SQLException && com.arkflame.mineclans.services.RenameRules.isNameClash(
                    ((SQLException) cause).getSQLState(), cause.getMessage())) {
                return false;
            }
            throw e;
        }
    }

    public boolean getFactionByName(String name, Faction faction) {
        final AtomicBoolean extracted = new AtomicBoolean(false);
        provider.executeSelectQuery(SELECT_FACTION_BY_NAME_QUERY, new ResultSetProcessor() {
            public void run(ResultSet resultSet) throws SQLException {
                extracted.set(extractFactionFromResultSet(resultSet, faction));
            };
        }, name);
        return extracted.get();
    }
}
