package com.arkflame.mineclans.commands.subcommands;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.api.MineClansAPI;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

public class FactionsWhoCommandTest {
    @Test
    public void displayingMembersDoesNotRemoveThemWhenProfilesAreUnavailableOrStale() {
        UUID owner = UUID.randomUUID();
        UUID missing = UUID.randomUUID();
        Faction faction = new Faction(UUID.randomUUID(), owner, "silver", "Silver");
        faction.getMembers().add(owner);
        faction.getMembers().add(missing);
        MineClansAPI api = new MineClansAPI(null, null, null, null) {
            @Override
            public FactionPlayer getFactionPlayer(UUID id) {
                return owner.equals(id) ? new FactionPlayer(owner) : null;
            }
        };
        assertEquals("", FactionsWhoCommand.buildMemberList(null, faction, api));
        assertTrue(faction.isMember(owner));
        assertTrue(faction.isMember(missing));
    }
}
