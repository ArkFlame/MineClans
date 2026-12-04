package com.arkflame.mineclans.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/**
 * The ordered side effects after a member leaves a clan, recorded through {@link MemberLeaveSteps.Sink}. The kick
 * path must reach the achievement debouncer ({@code clanChanged}) after the member row is gone.
 */
public class MemberLeaveStepsTest {
    private final UUID clanId = UUID.randomUUID();
    private final UUID playerId = UUID.randomUUID();
    private final Faction faction = new Faction(clanId, UUID.randomUUID(), "clan", "Clan");
    private final FactionPlayer member = new FactionPlayer(playerId);
    private final List<String> calls = new ArrayList<>();

    private final MemberLeaveSteps.Sink sink = new MemberLeaveSteps.Sink() {
        @Override
        public void redisUpdateFaction(UUID player) {
            calls.add("redis.updateFaction:" + player);
        }

        @Override
        public void redisRemovePlayer(UUID clan, UUID player) {
            calls.add("redis.removePlayer:" + clan + ":" + player);
        }

        @Override
        public void saveMember(FactionPlayer saved) {
            calls.add("save:" + saved.getPlayerId());
        }

        @Override
        public void removeMemberRow(UUID clan, UUID player) {
            calls.add("db.removeMember:" + clan + ":" + player);
        }

        @Override
        public void clearBankPrompt(FactionPlayer who) {
            calls.add("bank.clearPrompt:" + who.getPlayerId());
        }

        @Override
        public void fireLeave(Faction clan, FactionPlayer who, boolean byMember) {
            calls.add("event.memberLeave:" + byMember);
        }

        @Override
        public void clanChanged(UUID clan) {
            calls.add("clanChanged:" + clan);
        }

        @Override
        public void markLeft(Faction clan, UUID player, long now) {
            calls.add("cooldown.markLeft:" + now);
        }

        @Override
        public void clearMute(Faction clan, UUID player) {
            calls.add("mute.clearOnKick");
        }

        @Override
        public void audit(Faction clan, String actor, String action, String target) {
            calls.add("audit:" + action + ":" + actor + ":" + target);
        }
    };

    @Test
    public void aKickRunsTheAchievementDebouncerForTheClan() {
        MemberLeaveSteps.run(sink, faction, member, true, "Boss", "Victim", 1234L);

        assertTrue(calls.contains("clanChanged:" + clanId));
    }

    @Test
    public void theDebouncerRunsOnlyAfterTheMemberRowIsRemovedAndTheEventFired() {
        MemberLeaveSteps.run(sink, faction, member, true, "Boss", "Victim", 1234L);

        int removed = indexOfPrefix("db.removeMember:");
        int event = indexOfPrefix("event.memberLeave:");
        int changed = indexOfPrefix("clanChanged:");
        assertTrue("row removed before the evaluation", removed < changed);
        assertTrue("member-leave event fired before the evaluation", event < changed);
    }

    @Test
    public void aKickClearsTheMuteAndAuditsTheKickerAndTheTarget() {
        MemberLeaveSteps.run(sink, faction, member, true, "Boss", "Victim", 1234L);

        assertTrue(calls.contains("mute.clearOnKick"));
        assertTrue(calls.contains("audit:kick:Boss:Victim"));
        assertTrue(calls.contains("cooldown.markLeft:1234"));
        assertTrue(calls.contains("event.memberLeave:true"));
    }

    @Test
    public void aSelfLeaveStillEvaluatesButKeepsTheMuteAndAuditsALeave() {
        MemberLeaveSteps.run(sink, faction, member, false, "", "Victim", 99L);

        assertTrue(calls.contains("clanChanged:" + clanId));
        assertFalse(calls.contains("mute.clearOnKick"));
        assertTrue(calls.contains("audit:leave:Victim:"));
        assertTrue(calls.contains("event.memberLeave:false"));
    }

    @Test
    public void aKickClearsAPendingBankPromptForTheLeavingMember() {
        MemberLeaveSteps.run(sink, faction, member, true, "Boss", "Victim", 1234L);

        assertTrue(calls.contains("bank.clearPrompt:" + playerId));
    }

    @Test
    public void aSelfLeaveAlsoClearsAPendingBankPrompt() {
        MemberLeaveSteps.run(sink, faction, member, false, "", "Victim", 99L);

        assertTrue(calls.contains("bank.clearPrompt:" + playerId));
    }

    @Test
    public void theStepsRunInTheOriginalOrder() {
        MemberLeaveSteps.run(sink, faction, member, true, "Boss", "Victim", 1234L);

        List<String> kinds = new ArrayList<>();
        for (String call : calls) {
            kinds.add(call.substring(0, call.indexOf(':') < 0 ? call.length() : call.indexOf(':')));
        }
        assertEquals(java.util.Arrays.asList("redis.updateFaction", "redis.removePlayer", "save", "db.removeMember",
                "bank.clearPrompt", "event.memberLeave", "clanChanged", "cooldown.markLeft", "mute.clearOnKick",
                "audit"), kinds);
    }

    private int indexOfPrefix(String prefix) {
        for (int i = 0; i < calls.size(); i++) {
            if (calls.get(i).startsWith(prefix)) {
                return i;
            }
        }
        return -1;
    }
}
