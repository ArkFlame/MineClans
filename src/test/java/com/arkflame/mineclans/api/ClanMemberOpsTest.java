package com.arkflame.mineclans.api;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

public class ClanMemberOpsTest {
    private final FactionManager factions = new FactionManager(null);

    @Test
    public void targetListedAsMemberOfAnotherLoadedClanIsRefused() {
        UUID target = UUID.randomUUID();
        Faction other = factions.createFaction(UUID.randomUUID(), "Silver");
        other.getMembers().add(target);
        Faction inviting = factions.createFaction(UUID.randomUUID(), "Gold");

        FactionPlayer profile = new FactionPlayer(target);
        profile.setFactionId(other.getId());

        assertTrue(ClanMemberOps.isInOtherClan(factions, profile, inviting));
    }

    @Test
    public void targetAlreadyInTheInvitingClanIsNotReportedAsAnotherClan() {
        UUID target = UUID.randomUUID();
        Faction inviting = factions.createFaction(UUID.randomUUID(), "Gold");
        inviting.getMembers().add(target);

        FactionPlayer profile = new FactionPlayer(target);
        profile.setFactionId(inviting.getId());

        assertFalse(ClanMemberOps.isInOtherClan(factions, profile, inviting));
    }

    @Test
    public void targetWithoutAClanIsAllowed() {
        Faction inviting = factions.createFaction(UUID.randomUUID(), "Gold");
        assertFalse(ClanMemberOps.isInOtherClan(factions, new FactionPlayer(UUID.randomUUID()), inviting));
    }

    @Test
    public void unknownClanOnTheProfileIsAllowedAndLeftToJoinValidation() {
        // The recorded clan is not in the cache, so the check cannot prove membership.
        Faction inviting = factions.createFaction(UUID.randomUUID(), "Gold");
        FactionPlayer profile = new FactionPlayer(UUID.randomUUID());
        profile.setFactionId(UUID.randomUUID());

        assertFalse(ClanMemberOps.isInOtherClan(factions, profile, inviting));
    }

    @Test
    public void staleClanThatNoLongerListsTheTargetIsAllowed() {
        UUID target = UUID.randomUUID();
        Faction other = factions.createFaction(UUID.randomUUID(), "Silver");
        Faction inviting = factions.createFaction(UUID.randomUUID(), "Gold");

        FactionPlayer profile = new FactionPlayer(target);
        profile.setFactionId(other.getId());

        assertFalse(ClanMemberOps.isInOtherClan(factions, profile, inviting));
    }
}
