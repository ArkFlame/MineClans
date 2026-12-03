package com.arkflame.mineclans.commands.subcommands;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.models.ChunkCoordinate;

public class FactionsClaimsCommandTest {
    @Test
    public void claimNumbersAreStableWhenTheInputOrderChanges() {
        UUID faction = UUID.randomUUID();
        ChunkCoordinate first = new ChunkCoordinate(faction, 1, 2, "world", "server", null);
        ChunkCoordinate second = new ChunkCoordinate(faction, 9, 2, "world", "server", null);
        List<ChunkCoordinate> expected = Arrays.asList(first, second);
        assertEquals(expected, FactionsClaimsCommand.orderedClaims(expected));
        assertEquals(expected, FactionsClaimsCommand.orderedClaims(Arrays.asList(second, first)));
    }
}
