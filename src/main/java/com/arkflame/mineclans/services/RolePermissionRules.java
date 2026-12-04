package com.arkflame.mineclans.services;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.arkflame.mineclans.enums.Rank;

/**
 * Pure rules for the leader-only role permission editor. No Bukkit, no database: the menu and the command both ask
 * here before they touch {@link RolesService}.
 *
 * <p>The leader row is fixed. The leader always keeps every permission, and the right to edit is not a cell in the
 * table, so no configuration or click can lock the leader out of the editor.
 */
public final class RolePermissionRules {

    /** Why a toggle is refused, or {@link #ALLOW} when it may be applied. */
    public enum Decision {
        ALLOW,
        DENY_DISBANDED,
        DENY_NOT_LEADER,
        DENY_UNKNOWN_ROLE,
        DENY_LEADER_ROW,
        DENY_UNKNOWN_PERMISSION
    }

    private static final List<Rank> EDITABLE = Collections.unmodifiableList(Arrays.asList(
            Rank.COLEADER, Rank.MODERATOR, Rank.MEMBER, Rank.RECRUIT));

    private RolePermissionRules() {
    }

    /** Only the clan leader may open the editor, toggle a cell or reset the table. */
    public static boolean mayEdit(Rank viewer) {
        return viewer == Rank.LEADER;
    }

    /** Resetting to the configured defaults needs the leader and a clan that still exists. */
    public static boolean mayReset(Rank viewer, boolean disbanded) {
        return mayEdit(viewer) && !disbanded;
    }

    /**
     * Checks one toggle. The order is fixed so the first failing rule is the reason shown: a disbanded clan, then the
     * viewer, then the role, then the leader row, then the permission name.
     */
    public static Decision checkToggle(Rank viewer, Rank role, String permission, Collection<String> known,
            boolean disbanded) {
        if (disbanded) {
            return Decision.DENY_DISBANDED;
        }
        if (!mayEdit(viewer)) {
            return Decision.DENY_NOT_LEADER;
        }
        if (role == null) {
            return Decision.DENY_UNKNOWN_ROLE;
        }
        if (role == Rank.LEADER) {
            return Decision.DENY_LEADER_ROW;
        }
        String normalised = normalise(permission);
        if (normalised == null || known == null || !known.contains(normalised)) {
            return Decision.DENY_UNKNOWN_PERMISSION;
        }
        return Decision.ALLOW;
    }

    /** The rows the editor shows as changeable, highest rank first. The leader row is never in this list. */
    public static List<Rank> editableRoles() {
        return EDITABLE;
    }

    /**
     * The rank the viewer holds in the menu's clan, read from the live profile. Null when the profile is missing or
     * belongs to another clan, so a stale cache entry from elsewhere never grants the leader's editor.
     */
    public static Rank viewerRank(UUID menuClan, UUID profileClan, Rank profileRank) {
        if (menuClan == null || profileClan == null || !menuClan.equals(profileClan)) {
            return null;
        }
        return profileRank;
    }

    /** The value a toggle writes: the opposite of what the cell shows. */
    public static boolean nextValue(boolean current) {
        return !current;
    }

    /** Trims and lower-cases a permission name, as the commands and the stored keys do. Null when blank. */
    public static String normalise(String permission) {
        if (permission == null) {
            return null;
        }
        String trimmed = permission.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }
}
