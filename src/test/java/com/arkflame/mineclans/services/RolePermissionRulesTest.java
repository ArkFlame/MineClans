package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.services.RolePermissionRules.Decision;

public class RolePermissionRulesTest {
    private static final List<String> KNOWN = Arrays.asList("invite", "kick", "claim", "unclaim", "withdraw", "warp",
            "sethome", "chest");

    @Test
    public void onlyTheLeaderMayOpenTheEditor() {
        assertTrue(RolePermissionRules.mayEdit(Rank.LEADER));
        for (Rank rank : Rank.values()) {
            if (rank != Rank.LEADER) {
                assertFalse(rank + " must not edit role permissions", RolePermissionRules.mayEdit(rank));
            }
        }
        assertFalse(RolePermissionRules.mayEdit(null));
    }

    @Test
    public void theLeaderRowIsLockedForEveryPermission() {
        for (String permission : KNOWN) {
            assertEquals(permission, Decision.DENY_LEADER_ROW,
                    RolePermissionRules.checkToggle(Rank.LEADER, Rank.LEADER, permission, KNOWN, false));
        }
    }

    @Test
    public void theLeaderMayToggleAnEditableRow() {
        assertEquals(Decision.ALLOW,
                RolePermissionRules.checkToggle(Rank.LEADER, Rank.COLEADER, "kick", KNOWN, false));
        assertEquals(Decision.ALLOW,
                RolePermissionRules.checkToggle(Rank.LEADER, Rank.RECRUIT, "chest", KNOWN, false));
    }

    @Test
    public void aNonLeaderIsRefusedEvenOnAnEditableRow() {
        for (Rank viewer : new Rank[] { Rank.COLEADER, Rank.MODERATOR, Rank.MEMBER, Rank.RECRUIT }) {
            assertEquals(viewer.name(), Decision.DENY_NOT_LEADER,
                    RolePermissionRules.checkToggle(viewer, Rank.MEMBER, "invite", KNOWN, false));
        }
    }

    @Test
    public void aPermissionOutsideTheConfiguredListIsRefused() {
        assertEquals(Decision.DENY_UNKNOWN_PERMISSION,
                RolePermissionRules.checkToggle(Rank.LEADER, Rank.MEMBER, "fly", KNOWN, false));
        assertEquals(Decision.DENY_UNKNOWN_PERMISSION,
                RolePermissionRules.checkToggle(Rank.LEADER, Rank.MEMBER, null, KNOWN, false));
    }

    @Test
    public void permissionNamesMatchCaseAndSurroundingSpaceInsensitively() {
        assertEquals("kick", RolePermissionRules.normalise("  KICK "));
        assertEquals(Decision.ALLOW,
                RolePermissionRules.checkToggle(Rank.LEADER, Rank.MODERATOR, "  KICK ", KNOWN, false));
        assertEquals(null, RolePermissionRules.normalise("   "));
    }

    @Test
    public void aMissingRoleIsRefused() {
        assertEquals(Decision.DENY_UNKNOWN_ROLE,
                RolePermissionRules.checkToggle(Rank.LEADER, null, "kick", KNOWN, false));
    }

    @Test
    public void aDisbandedClanRefusesEveryChangeFirst() {
        assertEquals(Decision.DENY_DISBANDED,
                RolePermissionRules.checkToggle(Rank.LEADER, Rank.MEMBER, "kick", KNOWN, true));
        assertEquals(Decision.DENY_DISBANDED,
                RolePermissionRules.checkToggle(Rank.LEADER, Rank.LEADER, "kick", KNOWN, true));
    }

    @Test
    public void theEditorRightDoesNotDependOnThePermissionTable() {
        // A broken or empty configuration can never lock the leader out of the editor.
        assertTrue(RolePermissionRules.mayEdit(Rank.LEADER));
        assertEquals(Decision.DENY_LEADER_ROW,
                RolePermissionRules.checkToggle(Rank.LEADER, Rank.LEADER, "kick", Arrays.<String>asList(), false));
        assertFalse(RolePermissionRules.mayReset(Rank.MEMBER, false));
        assertTrue(RolePermissionRules.mayReset(Rank.LEADER, false));
    }

    @Test
    public void resetNeedsTheLeaderAndALiveClan() {
        assertFalse(RolePermissionRules.mayReset(Rank.COLEADER, false));
        assertFalse(RolePermissionRules.mayReset(Rank.LEADER, true));
        assertTrue(RolePermissionRules.mayReset(Rank.LEADER, false));
    }

    @Test
    public void editableRowsAreTheNonLeaderRolesFromTheHighestRankDown() {
        assertEquals(Arrays.asList(Rank.COLEADER, Rank.MODERATOR, Rank.MEMBER, Rank.RECRUIT),
                RolePermissionRules.editableRoles());
    }

    @Test
    public void theViewerKeepsTheirRankOnlyInsideTheMenusClan() {
        java.util.UUID clan = java.util.UUID.randomUUID();
        assertEquals(Rank.LEADER, RolePermissionRules.viewerRank(clan, clan, Rank.LEADER));
        assertEquals("a member of another clan is not the menu's leader",
                null, RolePermissionRules.viewerRank(clan, java.util.UUID.randomUUID(), Rank.LEADER));
        assertEquals("a player with no clan profile is not a leader", null,
                RolePermissionRules.viewerRank(clan, null, null));
        assertEquals(null, RolePermissionRules.viewerRank(null, clan, Rank.LEADER));
    }

    @Test
    public void aToggleFlipsTheCurrentValue() {
        assertFalse(RolePermissionRules.nextValue(true));
        assertTrue(RolePermissionRules.nextValue(false));
    }
}
