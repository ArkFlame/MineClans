package com.arkflame.mineclans.managers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.providers.DatabaseExecutor;

public class FactionPlayerUnknownNameTest {

    @Test
    public void unknownNameReturnsNullAndIsNotCached() {
        DatabaseExecutor executor = new DatabaseExecutor();
        try {
            // The DAO leaves the blank profile untouched when no row matches the name.
            FactionPlayerManager manager = new FactionPlayerManager(executor, () -> false) {
                @Override
                public FactionPlayer loadFactionPlayerFromDatabase(String name, FactionPlayer factionPlayer) {
                    return factionPlayer;
                }
            };

            assertNull(manager.getOrLoad("ghost"));
            assertNull(manager.getIfCached("ghost"));
        } finally {
            executor.shutdown();
        }
    }

    @Test
    public void knownNameLoadsProfileWithUuid() {
        DatabaseExecutor executor = new DatabaseExecutor();
        UUID id = UUID.randomUUID();
        try {
            FactionPlayerManager manager = new FactionPlayerManager(executor, () -> false) {
                @Override
                public FactionPlayer loadFactionPlayerFromDatabase(String name, FactionPlayer factionPlayer) {
                    factionPlayer.setId(id);
                    factionPlayer.setName(name);
                    return factionPlayer;
                }
            };

            FactionPlayer loaded = manager.getOrLoad("Known");

            assertEquals(id, loaded.getPlayerId());
            assertEquals(loaded, manager.getIfCached("Known"));
        } finally {
            executor.shutdown();
        }
    }
}
