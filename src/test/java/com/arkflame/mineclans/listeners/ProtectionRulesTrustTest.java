package com.arkflame.mineclans.listeners;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.claims.ClaimTrustRules;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.listeners.ProtectionRules.Capability;
import com.arkflame.mineclans.listeners.ProtectionRules.Grants;
import com.arkflame.mineclans.listeners.ProtectionRules.Relation;
import com.arkflame.mineclans.listeners.ProtectionRules.Trust;
import com.arkflame.mineclans.listeners.ProtectionRules.Verdict;
import static org.junit.Assert.assertSame;

/** The trust grant matrix: relation x trust state x action, plus the config key parsing. */
public class ProtectionRulesTrustTest {

    private static final UUID OWNER = UUID.randomUUID();

    private static final EnumSet<Capability> DEFAULT_ACTIONS =
            EnumSet.of(Capability.BUILD, Capability.BREAK, Capability.INTERACT);

    /** An outsider with no clan (actor faction null) acting in OWNER's claim, standing given by {@code standing}. */
    private static Verdict verdict(RelationType standing, Capability capability, Boolean trusted,
            EnumSet<Capability> actions, Grants grants) {
        return ProtectionRules.playerVerdict(OWNER, null, ProtectionRules.standingOf(standing), true, false,
                capability, grants, Trust.of(actions, trusted));
    }

    @Test
    public void trustedNeutralPlayerIsAllowedOnCoveredActions() {
        // Precomputed states: each trust answer picks the one instance built for it, with no per-event copy.
        Trust[] states = Trust.states(DEFAULT_ACTIONS);
        assertSame(states[0], Trust.state(states, null));
        assertSame(states[1], Trust.state(states, Boolean.FALSE));
        assertSame(states[2], Trust.state(states, Boolean.TRUE));
        assertEquals(Verdict.ALLOW, verdict(RelationType.NEUTRAL, Capability.BUILD, true, DEFAULT_ACTIONS,
                Grants.NONE));
        assertEquals(Verdict.ALLOW, verdict(RelationType.NEUTRAL, Capability.BREAK, true, DEFAULT_ACTIONS,
                Grants.NONE));
        assertEquals(Verdict.ALLOW, verdict(RelationType.NEUTRAL, Capability.INTERACT, true, DEFAULT_ACTIONS,
                Grants.NONE));
    }

    @Test
    public void untrustedNeutralPlayerIsDenied() {
        assertEquals(Verdict.DENY, verdict(RelationType.NEUTRAL, Capability.BUILD, false, DEFAULT_ACTIONS,
                Grants.NONE));
    }

    @Test
    public void containerIsDeniedWhenTrustDoesNotCoverIt() {
        // Default config: container-access is not in the trust action set, so a trusted player still cannot open chests.
        assertEquals(Verdict.DENY, verdict(RelationType.NEUTRAL, Capability.CONTAINER, true, DEFAULT_ACTIONS,
                Grants.NONE));
    }

    @Test
    public void containerAccessAllowedWhenConfiguredIn() {
        EnumSet<Capability> withContainers = EnumSet.of(Capability.CONTAINER);
        assertEquals(Verdict.ALLOW, verdict(RelationType.NEUTRAL, Capability.CONTAINER, true, withContainers,
                Grants.NONE));
    }

    @Test
    public void enemyIsNeverTrusted() {
        // Even a trust row cannot open an enemy's claim, for every covered action.
        for (Capability capability : Capability.values()) {
            EnumSet<Capability> all = EnumSet.allOf(Capability.class);
            assertEquals(Verdict.DENY, verdict(RelationType.ENEMY, capability, true, all, Grants.NONE));
        }
    }

    /**
     * Enemy in either direction blocks a stored trust grant. The actor-declared direction reaches the verdict as an
     * ENEMY standing; the owner-declared direction reaches it as the trust answer the listener builds, which must be
     * FALSE even when the cached row says TRUE.
     */
    @Test
    public void enemyInEitherDirectionIgnoresAnExistingGrant() {
        EnumSet<Capability> all = EnumSet.allOf(Capability.class);
        for (Capability capability : Capability.values()) {
            // Actor's clan declared the owner an enemy.
            assertEquals(Verdict.DENY, verdict(RelationType.ENEMY, capability, true, all, Grants.NONE));
            // Owner's clan declared the actor's clan an enemy; the actor's own standing is neutral.
            Boolean ownerSaysNo = ClaimTrustRules.trustAnswer(true, Boolean.TRUE);
            assertEquals(Verdict.DENY, verdict(RelationType.NEUTRAL, capability, ownerSaysNo, all, Grants.NONE));
            // Neither direction declared: the existing grant still applies.
            Boolean noEnemy = ClaimTrustRules.trustAnswer(false, Boolean.TRUE);
            assertEquals(Verdict.ALLOW, verdict(RelationType.NEUTRAL, capability, noEnemy, all, Grants.NONE));
        }
    }

    @Test
    public void trustOnlyAppliesAfterRelationGrants() {
        // An ally already allowed by a protection.yml grant passes without any trust lookup, even while trust loads.
        Grants allyBuild = Grants.builder().grant(Relation.ALLY, Capability.BUILD, true).build();
        assertEquals(Verdict.ALLOW, verdict(RelationType.ALLY, Capability.BUILD, null, DEFAULT_ACTIONS, allyBuild));
    }

    @Test
    public void coldTrustCacheDeniesWithLoadingOnlyForCoveredActions() {
        assertEquals(Verdict.DENY_LOADING, verdict(RelationType.NEUTRAL, Capability.BUILD, null, DEFAULT_ACTIONS,
                Grants.NONE));
        // A covered-out action stays a plain deny: no need to wait for the list.
        assertEquals(Verdict.DENY, verdict(RelationType.NEUTRAL, Capability.CONTAINER, null, DEFAULT_ACTIONS,
                Grants.NONE));
    }

    @Test
    public void trustOffMeansOnlyTheOldRulesApply() {
        assertEquals(Verdict.DENY, verdict(RelationType.NEUTRAL, Capability.BUILD, true, EnumSet.noneOf(
                Capability.class), Grants.NONE));
        assertEquals(Verdict.DENY, ProtectionRules.playerVerdict(OWNER, null,
                ProtectionRules.standingOf(RelationType.NEUTRAL), true, false, Capability.BUILD, Grants.NONE)
                );
    }

    @Test
    public void operatorAndWildernessIgnoreTrustEntirely() {
        assertEquals(Verdict.ALLOW, ProtectionRules.playerVerdict(OWNER, null, Relation.NEUTRAL, true, true,
                Capability.BUILD, Grants.NONE, Trust.OFF));
        assertEquals(Verdict.ALLOW, ProtectionRules.playerVerdict(null, null, Relation.NEUTRAL, false, false,
                Capability.BUILD, Grants.NONE, Trust.OFF));
    }

    @Test
    public void ownMembersAreAllowedWithoutTrust() {
        assertEquals(Verdict.ALLOW, ProtectionRules.playerVerdict(OWNER, OWNER, Relation.OWN, true, false,
                Capability.BREAK, Grants.NONE, Trust.of(DEFAULT_ACTIONS, false)));
    }

    @Test
    public void trustKeysParseAndUnknownKeysAreIgnored() {
        EnumSet<Capability> parsed = ProtectionRules.trustActions(Arrays.asList(
                "build", " Break ", "container-access", "fly", "", null));
        assertEquals(EnumSet.of(Capability.BUILD, Capability.BREAK, Capability.CONTAINER), parsed);
        assertEquals(EnumSet.noneOf(Capability.class), ProtectionRules.trustActions(null));
    }
}
