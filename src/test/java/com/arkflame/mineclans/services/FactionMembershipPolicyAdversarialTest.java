package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.services.FactionMembershipPolicy.Operation;
import com.arkflame.mineclans.services.FactionMembershipPolicy.PolicyResult;

public class FactionMembershipPolicyAdversarialTest {

    private final FactionMembershipPolicy policy = new FactionMembershipPolicy();

    @Test
    public void ownerIsProtectedFromLeaveAndKickEvenWhenAloneOrOverCounted() {
        UUID owner = UUID.randomUUID();
        assertEquals(PolicyResult.DENIED_OWNER_CANNOT_LEAVE, policy.evaluate(owner, owner, 1, Operation.LEAVE));
        assertEquals(PolicyResult.DENIED_OWNER_CANNOT_LEAVE, policy.evaluate(owner, owner, -4, Operation.LEAVE));
        assertEquals(PolicyResult.DENIED_OWNER_CANNOT_BE_KICKED,
                policy.evaluate(owner, owner, Integer.MAX_VALUE, Operation.KICK));
    }

    @Test
    public void factionWithoutOwnerLetsAnyMemberLeaveOrBeKicked() {
        UUID member = UUID.randomUUID();
        assertEquals(PolicyResult.ALLOWED, policy.evaluate(member, null, 3, Operation.LEAVE));
        assertEquals(PolicyResult.ALLOWED, policy.evaluate(member, null, 3, Operation.KICK));
    }

    @Test
    public void lastMemberAndCorruptedCountsAreDenied() {
        UUID member = UUID.randomUUID();
        UUID owner = UUID.randomUUID();
        assertEquals(PolicyResult.DENIED_LAST_MEMBER, policy.evaluate(member, owner, 1, Operation.LEAVE));
        assertEquals(PolicyResult.DENIED_LAST_MEMBER, policy.evaluate(member, owner, 0, Operation.KICK));
        assertEquals(PolicyResult.DENIED_CORRUPTED_FACTION, policy.evaluate(owner, owner, 0, Operation.DISBAND));
        assertEquals(PolicyResult.ALLOWED, policy.evaluate(owner, owner, 1, Operation.DISBAND));
    }

    @Test
    public void transferToSelfIsDeniedAndAdminDeleteAlwaysAllowed() {
        UUID owner = UUID.randomUUID();
        assertEquals(PolicyResult.DENIED_TRANSFER_TO_SELF, policy.evaluate(owner, owner, 5, Operation.TRANSFER));
        assertTrue(policy.isAllowed(UUID.randomUUID(), owner, 0, Operation.ADMIN_DELETE));
        assertFalse(policy.isAllowed(owner, owner, 1, Operation.LEAVE));
    }
}
