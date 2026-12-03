package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;

import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.services.FactionMembershipPolicy.Operation;
import com.arkflame.mineclans.services.FactionMembershipPolicy.PolicyResult;

public class FactionMembershipPolicyTest {
    @Test
    public void ordinaryMemberCanBeKickedButOwnerAndLastMemberCannot() {
        UUID owner = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        FactionMembershipPolicy policy = new FactionMembershipPolicy();
        assertEquals(PolicyResult.ALLOWED, policy.evaluate(member, owner, 2, Operation.KICK));
        assertEquals(PolicyResult.DENIED_OWNER_CANNOT_BE_KICKED, policy.evaluate(owner, owner, 2, Operation.KICK));
        assertEquals(PolicyResult.DENIED_LAST_MEMBER, policy.evaluate(member, owner, 1, Operation.KICK));
        assertEquals(PolicyResult.DENIED_LAST_MEMBER, policy.evaluate(member, owner, 1, Operation.LEAVE));
        assertEquals(PolicyResult.DENIED_OWNER_CANNOT_LEAVE, policy.evaluate(owner, owner, 1, Operation.LEAVE));
    }
}
