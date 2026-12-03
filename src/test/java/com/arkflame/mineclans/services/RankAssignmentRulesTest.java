package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

import com.arkflame.mineclans.api.results.RankChangeResult.RankChangeResultType;
import com.arkflame.mineclans.enums.Rank;

public class RankAssignmentRulesTest {

    private static RankChangeResultType promote(Rank sender, Rank target, Rank requested) {
        return RankAssignmentRules.checkAssignment(true, sender, target, requested);
    }

    private static RankChangeResultType demote(Rank sender, Rank target, Rank requested) {
        return RankAssignmentRules.checkAssignment(false, sender, target, requested);
    }

    @Test
    public void promoteToAnyRankStrictlyBetweenTargetAndSenderIsAllowed() {
        assertEquals(RankChangeResultType.SUCCESS, promote(Rank.LEADER, Rank.RECRUIT, Rank.MEMBER));
        assertEquals(RankChangeResultType.SUCCESS, promote(Rank.LEADER, Rank.RECRUIT, Rank.MODERATOR));
        assertEquals(RankChangeResultType.SUCCESS, promote(Rank.LEADER, Rank.MEMBER, Rank.COLEADER));
    }

    @Test
    public void promoteNeverAssignsLeadership() {
        assertEquals(RankChangeResultType.CANNOT_PROMOTE_TO_LEADER, promote(Rank.LEADER, Rank.COLEADER, Rank.LEADER));
    }

    @Test
    public void promoteMustRaiseTheTargetRank() {
        assertEquals(RankChangeResultType.CANNOT_PROMOTE, promote(Rank.LEADER, Rank.MODERATOR, Rank.MEMBER));
        assertEquals(RankChangeResultType.CANNOT_PROMOTE, promote(Rank.LEADER, Rank.MEMBER, Rank.MEMBER));
    }

    @Test
    public void promoteCannotReachOrPassTheSenderRank() {
        assertEquals(RankChangeResultType.SUPERIOR_RANK, promote(Rank.COLEADER, Rank.RECRUIT, Rank.COLEADER));
        assertEquals(RankChangeResultType.SUPERIOR_RANK, promote(Rank.MODERATOR, Rank.RECRUIT, Rank.COLEADER));
    }

    @Test
    public void promoteRefusesTargetsAtOrAboveTheSender() {
        assertEquals(RankChangeResultType.SUPERIOR_RANK, promote(Rank.MODERATOR, Rank.MODERATOR, Rank.RECRUIT));
        assertEquals(RankChangeResultType.SUPERIOR_RANK, promote(Rank.MEMBER, Rank.COLEADER, Rank.RECRUIT));
    }

    @Test
    public void demoteToAnyLowerRankIsAllowed() {
        assertEquals(RankChangeResultType.SUCCESS, demote(Rank.LEADER, Rank.MODERATOR, Rank.RECRUIT));
        assertEquals(RankChangeResultType.SUCCESS, demote(Rank.LEADER, Rank.COLEADER, Rank.MEMBER));
    }

    @Test
    public void demoteMustLowerTheTargetRank() {
        assertEquals(RankChangeResultType.CANNOT_DEMOTE, demote(Rank.LEADER, Rank.MEMBER, Rank.MEMBER));
        assertEquals(RankChangeResultType.CANNOT_DEMOTE, demote(Rank.LEADER, Rank.MEMBER, Rank.MODERATOR));
        assertEquals(RankChangeResultType.CANNOT_DEMOTE, demote(Rank.LEADER, Rank.RECRUIT, Rank.RECRUIT));
    }

    @Test
    public void demoteNeverAssignsLeadershipAndRespectsSenderRank() {
        assertEquals(RankChangeResultType.CANNOT_DEMOTE, demote(Rank.LEADER, Rank.COLEADER, Rank.LEADER));
        assertEquals(RankChangeResultType.SUPERIOR_RANK, demote(Rank.MODERATOR, Rank.MODERATOR, Rank.RECRUIT));
    }

    @Test
    public void missingRanksAreRefused() {
        assertEquals(RankChangeResultType.CANNOT_PROMOTE, promote(Rank.LEADER, Rank.RECRUIT, null));
        assertEquals(RankChangeResultType.CANNOT_DEMOTE, demote(null, Rank.MEMBER, Rank.RECRUIT));
    }

    @Test
    public void assignableRanksAreStrictlyBelowTheSenderHighestFirstWithoutLeader() {
        assertEquals(Arrays.asList(Rank.COLEADER, Rank.MODERATOR, Rank.MEMBER, Rank.RECRUIT),
                RankAssignmentRules.assignable(Rank.LEADER));
        assertEquals(Arrays.asList(Rank.MODERATOR, Rank.MEMBER, Rank.RECRUIT),
                RankAssignmentRules.assignable(Rank.COLEADER));
        assertEquals(Collections.emptyList(), RankAssignmentRules.assignable(Rank.RECRUIT));
        assertEquals(Collections.emptyList(), RankAssignmentRules.assignable(null));
    }

    @Test
    public void rankNamesAreLowerCaseAndCommaSeparated() {
        assertEquals("coleader, moderator, member, recruit",
                RankAssignmentRules.namesText(RankAssignmentRules.assignable(Rank.LEADER)));
    }

    @Test
    public void rankArgumentParsesCaseInsensitivelyAndRejectsUnknownNames() {
        assertEquals(Rank.COLEADER, RolesService.parseRole("coLeader"));
        assertEquals(Rank.RECRUIT, RolesService.parseRole("RECRUIT"));
        assertNull(RolesService.parseRole("owner"));
        assertNull(RolesService.parseRole(null));
    }
}
