package com.arkflame.mineclans.api;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.api.results.AddKillResult;
import com.arkflame.mineclans.api.results.AddKillResult.AddKillResultType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.models.Relation;

/** Kill bookkeeping through the {@link ClanCombatOps.KillPorts} seam: no database, no plugin instance. */
public class ClanCombatOpsKillTest {

    private static final class FakeKillPorts implements ClanCombatOps.KillPorts {
        final List<String> events = new ArrayList<>();

        @Override
        public void persistPlayer(FactionPlayer player) {
            events.add("persistPlayer");
        }

        @Override
        public void persistFaction(Faction faction) {
            events.add("persistFaction");
        }

        @Override
        public void recordWarKill(UUID killerFaction, UUID victimFaction) {
            events.add("warKill");
        }
    }

    @Test
    public void noClanMeansNoKill() {
        FakeKillPorts ports = new FakeKillPorts();

        AddKillResult result = ClanCombatOps.recordKill(new FactionPlayer(UUID.randomUUID()), null,
                UUID.randomUUID(), null, ports);

        assertEquals(AddKillResultType.NO_FACTION, result.getType());
        assertEquals(0, ports.events.size());
    }

    @Test
    public void sameClanKillIsIgnoredWithoutPersistence() {
        Faction clan = new Faction(UUID.randomUUID());
        FakeKillPorts ports = new FakeKillPorts();

        AddKillResult result = ClanCombatOps.recordKill(new FactionPlayer(UUID.randomUUID()), clan,
                UUID.randomUUID(), clan, ports);

        assertEquals(AddKillResultType.SAME_FACTION, result.getType());
        assertEquals(0, ports.events.size());
    }

    /** An enemy's member killed once: player then clan are each persisted once, then the war kill is recorded. */
    @Test
    public void enemyKillPersistsEachStoreOnceInOrderAndCountsAWarKill() {
        Faction clan = new Faction(UUID.randomUUID());
        Faction enemy = new Faction(UUID.randomUUID());
        clan.setRelation(enemy.getId(), new Relation(clan.getId(), enemy.getId(), "ENEMY"));
        FakeKillPorts ports = new FakeKillPorts();

        AddKillResult result = ClanCombatOps.recordKill(new FactionPlayer(UUID.randomUUID()), clan,
                UUID.randomUUID(), enemy, ports);

        assertEquals(AddKillResultType.SUCCESS, result.getType());
        assertEquals(Arrays.asList("persistPlayer", "persistFaction", "warKill"), ports.events);
    }

    /** The same victim again: nothing new counts, so nothing is written and no war kill is recorded. */
    @Test
    public void repeatVictimChangesNothing() {
        Faction clan = new Faction(UUID.randomUUID());
        FactionPlayer killer = new FactionPlayer(UUID.randomUUID());
        UUID victim = UUID.randomUUID();
        ClanCombatOps.recordKill(killer, clan, victim, null, new FakeKillPorts());
        FakeKillPorts ports = new FakeKillPorts();

        AddKillResult result = ClanCombatOps.recordKill(killer, clan, victim, null, ports);

        assertEquals(AddKillResultType.ALREADY_KILLED, result.getType());
        assertEquals(0, ports.events.size());
    }
}
