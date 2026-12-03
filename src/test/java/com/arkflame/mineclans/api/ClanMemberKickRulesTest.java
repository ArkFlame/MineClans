package com.arkflame.mineclans.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.api.results.KickResult.KickResultType;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.models.Faction;

/**
 * Characterization of the kick rule chain in {@link ClanMemberOps#kick}. The rules run in
 * this order: kicker rank, target clan, owner or leader target, different clan, self, rank.
 */
public class ClanMemberKickRulesTest {
    private final FactionManager factions = new FactionManager(null);

    @Test
    public void memberBelowModeratorCannotKick() {
        assertEquals(KickResultType.NOT_MODERATOR, ClanMemberOps.kickerRefusal(Rank.MEMBER));
        assertEquals(KickResultType.NOT_MODERATOR, ClanMemberOps.kickerRefusal(Rank.RECRUIT));
    }

    @Test
    public void moderatorAndAboveMayKick() {
        assertNull(ClanMemberOps.kickerRefusal(Rank.MODERATOR));
        assertNull(ClanMemberOps.kickerRefusal(Rank.COLEADER));
        assertNull(ClanMemberOps.kickerRefusal(Rank.LEADER));
    }

    @Test
    public void targetWithoutClanIsNoFaction() {
        assertEquals(KickResultType.NO_FACTION,
                ClanMemberOps.targetRefusal(null, UUID.randomUUID(), Rank.RECRUIT, null, null, null));
    }

    @Test
    public void clanOwnerCannotBeKicked() {
        Faction clan = factions.createFaction(UUID.randomUUID(), "Owned");
        UUID owner = clan.getOwner();
        assertEquals(KickResultType.FACTION_OWNER,
                ClanMemberOps.targetRefusal(clan, owner, Rank.RECRUIT, null, null, null));
    }

    @Test
    public void leaderRankIsProtectedEvenWhenNotOwner() {
        Faction clan = factions.createFaction(UUID.randomUUID(), "Leaders");
        UUID other = UUID.randomUUID();
        clan.getMembers().add(other);
        clan.setRank(other, Rank.LEADER);
        assertEquals(KickResultType.FACTION_OWNER,
                ClanMemberOps.targetRefusal(clan, other, Rank.LEADER, null, null, null));
    }

    @Test
    public void kickerFromAnotherClanIsRefusedBeforeSelfAndRankChecks() {
        Faction target = factions.createFaction(UUID.randomUUID(), "Target");
        Faction kickerClan = factions.createFaction(UUID.randomUUID(), "Kicker");
        UUID member = UUID.randomUUID();
        target.getMembers().add(member);
        assertEquals(KickResultType.DIFFERENT_FACTION,
                ClanMemberOps.targetRefusal(target, member, Rank.MEMBER, kickerClan, UUID.randomUUID(), Rank.LEADER));
    }

    @Test
    public void kickingYourselfIsRefused() {
        Faction clan = factions.createFaction(UUID.randomUUID(), "Self");
        UUID self = UUID.randomUUID();
        clan.getMembers().add(self);
        assertEquals(KickResultType.NOT_YOURSELF,
                ClanMemberOps.targetRefusal(clan, self, Rank.MODERATOR, clan, self, Rank.MODERATOR));
    }

    @Test
    public void equalOrHigherRankTargetIsSuperior() {
        Faction clan = factions.createFaction(UUID.randomUUID(), "Ranks");
        UUID mod = UUID.randomUUID();
        UUID kicker = UUID.randomUUID();
        clan.getMembers().add(mod);
        clan.getMembers().add(kicker);
        assertEquals(KickResultType.SUPERIOR_RANK,
                ClanMemberOps.targetRefusal(clan, mod, Rank.MODERATOR, clan, kicker, Rank.MODERATOR));
        assertEquals(KickResultType.SUPERIOR_RANK,
                ClanMemberOps.targetRefusal(clan, mod, Rank.COLEADER, clan, kicker, Rank.MODERATOR));
    }

    @Test
    public void lowerRankTargetInSameClanPasses() {
        Faction clan = factions.createFaction(UUID.randomUUID(), "Lower");
        UUID member = UUID.randomUUID();
        UUID mod = UUID.randomUUID();
        clan.getMembers().add(member);
        clan.getMembers().add(mod);
        assertNull(ClanMemberOps.targetRefusal(clan, member, Rank.MEMBER, clan, mod, Rank.MODERATOR));
    }

    @Test
    public void consoleKickSkipsSelfAndRankChecks() {
        Faction clan = factions.createFaction(UUID.randomUUID(), "Console");
        UUID member = UUID.randomUUID();
        clan.getMembers().add(member);
        assertNull(ClanMemberOps.targetRefusal(clan, member, Rank.MODERATOR, null, null, null));
    }

    @Test
    public void notMemberAnymoreIsAlreadyKicked() {
        assertEquals(KickResultType.ALREADY_KICKED, ClanMemberOps.memberRemovalRefusal(false, 5));
    }

    @Test
    public void lastMemberCannotBeRemoved() {
        assertEquals(KickResultType.LAST_MEMBER, ClanMemberOps.memberRemovalRefusal(true, 1));
        assertNull(ClanMemberOps.memberRemovalRefusal(true, 2));
    }
}
