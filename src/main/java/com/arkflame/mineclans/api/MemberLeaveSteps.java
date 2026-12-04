package com.arkflame.mineclans.api;

import java.util.UUID;

import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/**
 * The ordered side effects after a member leaves a clan by a kick or by their own leave. The order is the contract:
 * caches and the database are updated first, then the member-leave event fires, then the achievement debouncer is
 * asked to re-evaluate the clan (it must see the member row already gone), then the cooldown, mute and audit steps.
 *
 * <p>The steps only name the collaborators through {@link Sink}, so a test can record the order without a server. The
 * server supplies a sink that calls the real redis, DAO, event, achievement, cooldown, mute and audit code.
 */
final class MemberLeaveSteps {

    /** One method per side effect, in the order {@link #run} calls them. */
    interface Sink {
        void redisUpdateFaction(UUID player);

        void redisRemovePlayer(UUID clan, UUID player);

        void saveMember(FactionPlayer member);

        void removeMemberRow(UUID clan, UUID player);

        /** Clears a pending chat amount prompt: a member who left cannot finish a deposit or withdraw. */
        void clearBankPrompt(FactionPlayer member);

        void fireLeave(Faction faction, FactionPlayer member, boolean byMember);

        /** Asks the achievement debouncer to re-evaluate the clan. */
        void clanChanged(UUID clan);

        void markLeft(Faction faction, UUID player, long now);

        void clearMute(Faction faction, UUID player);

        void audit(Faction faction, String actor, String action, String target);
    }

    private MemberLeaveSteps() {
    }

    /**
     * @param byMember true for a kick by a clan member, false for a self-leave
     * @param kickerName the kicker's name; ignored for a self-leave
     * @param playerName the leaving player's name
     */
    static void run(Sink sink, Faction faction, FactionPlayer member, boolean byMember, String kickerName,
            String playerName, long now) {
        UUID player = member.getPlayerId();
        UUID clan = faction.getId();

        sink.redisUpdateFaction(player);
        sink.redisRemovePlayer(clan, player);
        sink.saveMember(member);
        sink.removeMemberRow(clan, player);
        sink.clearBankPrompt(member);
        sink.fireLeave(faction, member, byMember);
        sink.clanChanged(clan);
        // A kick or a self-leave both start the rejoin cooldown and show up in the audit log.
        sink.markLeft(faction, player, now);
        if (byMember) {
            // A kicked member does not keep a clan mute into a later rejoin.
            sink.clearMute(faction, player);
            sink.audit(faction, kickerName, "kick", playerName);
        } else {
            sink.audit(faction, playerName, "leave", "");
        }
    }
}
