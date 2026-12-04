package com.arkflame.mineclans.providers.daos.sql;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.claims.ClaimFillRules;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.processors.ResultSetProcessor;

public class ClaimedChunksDAO implements ClaimedChunks.Store {
    private final String TABLE_NAME;

    protected final String CREATE_TABLES_QUERY;
    protected final String CLAIM_CHUNK_QUERY;
    protected final String UNCLAIM_CHUNK_QUERY;
    protected final String UNCLAIM_ALL_CHUNKS_QUERY;
    protected final String GET_CHUNK_OWNER_QUERY;
    protected final String GET_CLAIMED_CHUNKS_QUERY;
    protected final String GET_CLAIMED_CHUNK_COUNT_QUERY;
    protected final String GET_ALL_CLAIMED_CHUNKS_QUERY;

    private final DatabaseProvider provider;

    public ClaimedChunksDAO(DatabaseProvider provider) {
        this.provider = provider;
        MineClans.SqlTableNames names = MineClans.getSqlTableNames();
        this.TABLE_NAME = names.getChunks();
        String factions = names.getFactions();

        this.CREATE_TABLES_QUERY = "CREATE TABLE IF NOT EXISTS " + TABLE_NAME + " (" +
                "faction_id CHAR(36) NOT NULL," +
                "chunk_x INT NOT NULL," +
                "chunk_z INT NOT NULL," +
                "server_name VARCHAR(64) NOT NULL," +
                "world_name VARCHAR(64) NOT NULL," +
                "claim_date TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP," +
                "PRIMARY KEY (faction_id, chunk_x, chunk_z, server_name, world_name)," +
                "FOREIGN KEY (faction_id) REFERENCES " + factions + "(faction_id) ON DELETE CASCADE)";
        this.CLAIM_CHUNK_QUERY = "INSERT INTO " + TABLE_NAME + " (faction_id, chunk_x, chunk_z, server_name, world_name, claim_date) " +
                "VALUES (?, ?, ?, ?, ?, ?) " +
                provider.getDialect().upsertClause("faction_id, chunk_x, chunk_z, server_name, world_name", "claim_date");
        this.UNCLAIM_CHUNK_QUERY = "DELETE FROM " + TABLE_NAME + " WHERE chunk_x = ? AND chunk_z = ? AND server_name = ? AND world_name = ?";
        this.UNCLAIM_ALL_CHUNKS_QUERY = "DELETE FROM " + TABLE_NAME + " WHERE faction_id = ?";
        this.GET_CHUNK_OWNER_QUERY = "SELECT faction_id, chunk_x, chunk_z, server_name, world_name, claim_date FROM " + TABLE_NAME + " "
                + "WHERE chunk_x = ? AND chunk_z = ? AND server_name = ? AND world_name = ?";
        this.GET_CLAIMED_CHUNKS_QUERY = "SELECT chunk_x, chunk_z, server_name, world_name, claim_date FROM " + TABLE_NAME + " WHERE faction_id = ?";
        this.GET_CLAIMED_CHUNK_COUNT_QUERY = "SELECT COUNT(*) AS count FROM " + TABLE_NAME + " WHERE faction_id = ?";
        this.GET_ALL_CLAIMED_CHUNKS_QUERY = "SELECT faction_id, chunk_x, chunk_z, server_name, world_name, claim_date FROM " + TABLE_NAME + "";
    }

    public void createTable() {
        provider.executeUpdateQuery(CREATE_TABLES_QUERY);
    }

    // Legacy column layout preserved for compatibility: server_name stores the world name
    // and world_name stores the server name, matching existing databases.
    public void claimChunk(UUID factionId, int chunkX, int chunkZ, String worldName, String serverName) {
        provider.executeUpdateQuery(CLAIM_CHUNK_QUERY, factionId.toString(), chunkX, chunkZ, worldName,
                serverName, new Timestamp(System.currentTimeMillis()));
    }

    public void unclaimChunk(int chunkX, int chunkZ, String worldName, String serverName) {
        provider.executeUpdateQuery(UNCLAIM_CHUNK_QUERY, chunkX, chunkZ, worldName, serverName);
    }

    /**
     * One transaction: checks every cell is unowned, then inserts them all. Any owned cell, or any SQL error, rolls
     * the whole batch back, so the caller either gets every chunk or none.
     */
    @Override
    public boolean claimChunksIfFree(UUID factionId, List<ClaimFillRules.Cell> cells, String worldName,
            String serverName) {
        return provider.withTransaction(connection -> {
            for (ClaimFillRules.Cell cell : cells) {
                boolean owned = provider.executeQuery(connection, "claimChunksIfFree", GET_CHUNK_OWNER_QUERY,
                        ResultSet::next, cell.x, cell.z, worldName, serverName);
                if (owned) {
                    return false;
                }
            }
            Timestamp now = new Timestamp(System.currentTimeMillis());
            for (ClaimFillRules.Cell cell : cells) {
                provider.executeUpdate(connection, "claimChunksIfFree", CLAIM_CHUNK_QUERY, factionId.toString(),
                        cell.x, cell.z, worldName, serverName, now);
            }
            return true;
        });
    }

    public void unclaimAllChunks(UUID factionId) {
        provider.executeUpdateQuery(UNCLAIM_ALL_CHUNKS_QUERY, factionId.toString());
    }

    public ChunkCoordinate getChunkOwner(int chunkX, int chunkZ, String worldName, String serverName) {
        final AtomicReference<ChunkCoordinate> result = new AtomicReference<>(null);
        provider.executeSelectQuery(GET_CHUNK_OWNER_QUERY, new ResultSetProcessor() {
            public void run(ResultSet resultSet) throws SQLException {
                if (resultSet.next()) {
                    UUID factionId = UUID.fromString(resultSet.getString("faction_id"));
                    int x = resultSet.getInt("chunk_x");
                    int z = resultSet.getInt("chunk_z");
                    String storedWorld = resultSet.getString("server_name");
                    String storedServer = resultSet.getString("world_name");
                    Date claimDate = resultSet.getTimestamp("claim_date");
                    result.set(new ChunkCoordinate(factionId, x, z, storedWorld, storedServer, claimDate));
                }
            };
        }, chunkX, chunkZ, worldName, serverName);
        return result.get();
    }

    public Set<ChunkCoordinate> getClaimedChunks(UUID factionId) {
        final AtomicReference<Set<ChunkCoordinate>> chunks = new AtomicReference<>(new HashSet<>());
        provider.executeSelectQuery(GET_CLAIMED_CHUNKS_QUERY, new ResultSetProcessor() {
            public void run(ResultSet resultSet) throws SQLException {
                Set<ChunkCoordinate> chunkSet = new HashSet<>();
                while (resultSet.next()) {
                    int x = resultSet.getInt("chunk_x");
                    int z = resultSet.getInt("chunk_z");
                    String storedWorld = resultSet.getString("server_name");
                    String storedServer = resultSet.getString("world_name");
                    Date claimDate = resultSet.getTimestamp("claim_date");
                    chunkSet.add(new ChunkCoordinate(factionId, x, z, storedWorld, storedServer, claimDate));
                }
                chunks.set(chunkSet);
            };
        }, factionId.toString());
        return chunks.get();
    }

    public int getClaimedChunkCount(UUID factionId) {
        final AtomicReference<Integer> count = new AtomicReference<>(0);
        provider.executeSelectQuery(GET_CLAIMED_CHUNK_COUNT_QUERY, new ResultSetProcessor() {
            public void run(ResultSet resultSet) throws SQLException {
                if (resultSet.next()) {
                    count.set(resultSet.getInt("count"));
                }
            };
        }, factionId.toString());
        return count.get();
    }

    public Map<UUID, Set<ChunkCoordinate>> getAllClaimedChunks() {
        final AtomicReference<Map<UUID, Set<ChunkCoordinate>>> result = new AtomicReference<>(new ConcurrentHashMap<>());
        provider.executeSelectQuery(GET_ALL_CLAIMED_CHUNKS_QUERY, new ResultSetProcessor() {
            public void run(ResultSet resultSet) throws SQLException {
                Map<UUID, Set<ChunkCoordinate>> chunksMap = new ConcurrentHashMap<>();
                while (resultSet.next()) {
                    UUID factionId = UUID.fromString(resultSet.getString("faction_id"));
                    int x = resultSet.getInt("chunk_x");
                    int z = resultSet.getInt("chunk_z");
                    String storedWorld = resultSet.getString("server_name");
                    String storedServer = resultSet.getString("world_name");
                    Date claimDate = resultSet.getTimestamp("claim_date");

                    chunksMap.computeIfAbsent(factionId, k -> ConcurrentHashMap.newKeySet())
                            .add(new ChunkCoordinate(factionId, x, z, storedWorld, storedServer, claimDate));
                }
                result.set(chunksMap);
            };
        });
        return result.get();
    }
}
