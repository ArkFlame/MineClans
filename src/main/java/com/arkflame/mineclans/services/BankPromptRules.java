package com.arkflame.mineclans.services;

import com.arkflame.mineclans.menus.EnteringType;

/** Pure rules for when a pending bank amount prompt must be dropped by a change of rank. */
public final class BankPromptRules {

    private BankPromptRules() {
    }

    /**
     * @param pending the armed prompt type, or null when none is pending
     * @param withdrawAllowedAfter whether the member's rank after the change still has the withdraw permission
     * @return true when the pending prompt needs a permission the member no longer has and must be cancelled
     */
    public static boolean mustCancelAfterRankChange(EnteringType pending, boolean withdrawAllowedAfter) {
        return pending == EnteringType.WITHDRAWAL && !withdrawAllowedAfter;
    }
}
