package com.arkflame.mineclans.services;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.arkflame.mineclans.api.results.RankChangeResult.RankChangeResultType;
import com.arkflame.mineclans.enums.Rank;

/**
 * Pure rules for /f promote and /f demote with an explicit rank argument. A sender may only
 * assign ranks strictly below their own; leadership is never assigned here (owner transfer is a
 * separate command). Without an explicit rank the caller keeps the one-step default.
 */
public final class RankAssignmentRules {

    private RankAssignmentRules() {
    }

    /**
     * Checks an explicit assignment of {@code requested} to a target whose current rank is
     * {@code target}, performed by a sender of rank {@code sender}.
     *
     * @return {@link RankChangeResultType#SUCCESS} when allowed, otherwise the reason it is refused
     */
    public static RankChangeResultType checkAssignment(boolean promote, Rank sender, Rank target, Rank requested) {
        if (sender == null || target == null || requested == null) {
            return promote ? RankChangeResultType.CANNOT_PROMOTE : RankChangeResultType.CANNOT_DEMOTE;
        }
        if (requested == Rank.LEADER) {
            return promote ? RankChangeResultType.CANNOT_PROMOTE_TO_LEADER : RankChangeResultType.CANNOT_DEMOTE;
        }
        if (target.isEqualOrHigherThan(sender)) {
            return RankChangeResultType.SUPERIOR_RANK;
        }
        if (requested.isEqualOrHigherThan(sender)) {
            return RankChangeResultType.SUPERIOR_RANK;
        }
        if (promote) {
            return requested.getScore() > target.getScore()
                    ? RankChangeResultType.SUCCESS
                    : RankChangeResultType.CANNOT_PROMOTE;
        }
        return requested.isLowerThan(target) ? RankChangeResultType.SUCCESS : RankChangeResultType.CANNOT_DEMOTE;
    }

    /** Lower-case rank names joined with ", " for messages and tab completion. */
    public static String namesText(List<Rank> ranks) {
        StringBuilder text = new StringBuilder();
        for (Rank rank : ranks) {
            if (text.length() > 0) {
                text.append(", ");
            }
            text.append(rank.name().toLowerCase(Locale.ROOT));
        }
        return text.toString();
    }

    /** Ranks a sender of {@code sender} rank may hand out explicitly, highest first, never LEADER. */
    public static List<Rank> assignable(Rank sender) {
        List<Rank> ranks = new ArrayList<>();
        if (sender == null) {
            return ranks;
        }
        for (Rank rank : Rank.values()) {
            if (rank != Rank.LEADER && rank.isLowerThan(sender)) {
                ranks.add(rank);
            }
        }
        ranks.sort((a, b) -> Integer.compare(b.getScore(), a.getScore()));
        return ranks;
    }
}
