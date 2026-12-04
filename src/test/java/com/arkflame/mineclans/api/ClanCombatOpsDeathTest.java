package com.arkflame.mineclans.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.api.results.AddDeathResult;
import com.arkflame.mineclans.api.results.AddDeathResult.AddDeathResultState;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/**
 * Death bookkeeping through the {@link ClanCombatOps.DeathPorts} seam: no database, no redis, no plugin instance.
 */
public class ClanCombatOpsDeathTest {

    /** Records every side effect in call order. */
    private static final class FakePorts implements ClanCombatOps.DeathPorts {
        final List<String> events = new ArrayList<>();
        double loss;
        Faction clan;
        RuntimeException persistError;

        @Override
        public double configuredPowerLoss() {
            return loss;
        }

        @Override
        public Faction clanOf(FactionPlayer player) {
            return clan;
        }

        @Override
        public void refreshClanPower(Faction c) {
            events.add("refresh");
        }

        @Override
        public void persist(FactionPlayer player) {
            if (persistError != null) {
                throw persistError;
            }
            events.add("persist");
        }

        @Override
        public void publishPowerChange(UUID playerId, double delta) {
            events.add("publish:" + delta);
        }
    }

    private static FactionPlayer player(double power) {
        FactionPlayer p = new FactionPlayer(UUID.randomUUID());
        p.setPower(power);
        return p;
    }

    @Test
    public void deathTakesTheConfiguredLossFromPower() {
        FakePorts ports = new FakePorts();
        ports.loss = 2.0;
        FactionPlayer p = player(5.0);

        AddDeathResult result = ClanCombatOps.recordDeath(p, ports);

        assertEquals(AddDeathResultState.SUCCESS, result.getState());
        assertEquals(3.0, p.getPower(), 1e-9);
        assertEquals(1, p.getDeaths());
    }

    /** Power loss is clamped at the floor that FactionPlayer.setPower enforces (-10); no config key sets it. */
    @Test
    public void powerLossStopsAtTheFloor() {
        FakePorts ports = new FakePorts();
        ports.loss = 1000.0;
        FactionPlayer p = player(0.0);

        ClanCombatOps.recordDeath(p, ports);

        assertEquals(-10.0, p.getPower(), 1e-9);
    }

    @Test
    public void zeroOrNegativeLossOnlyCountsTheDeathAndPersists() {
        FakePorts ports = new FakePorts();
        ports.loss = -4.0;
        ports.clan = new Faction(UUID.randomUUID());
        FactionPlayer p = player(5.0);

        ClanCombatOps.recordDeath(p, ports);

        assertEquals(5.0, p.getPower(), 1e-9);
        assertEquals(1, p.getDeaths());
        assertEquals(Arrays.asList("persist"), ports.events);
    }

    @Test
    public void clanTotalIsRefreshedOnlyForAPositiveLossInAClan() {
        FakePorts withClan = new FakePorts();
        withClan.loss = 2.0;
        withClan.clan = new Faction(UUID.randomUUID());
        ClanCombatOps.recordDeath(player(5.0), withClan);
        assertTrue(withClan.events.contains("refresh"));

        FakePorts noClan = new FakePorts();
        noClan.loss = 2.0;
        ClanCombatOps.recordDeath(player(5.0), noClan);
        assertTrue(!noClan.events.contains("refresh"));
    }

    @Test
    public void persistsOnceAfterThePowerAndClanStepsInOrder() {
        FakePorts ports = new FakePorts();
        ports.loss = 2.0;
        ports.clan = new Faction(UUID.randomUUID());

        ClanCombatOps.recordDeath(player(5.0), ports);

        assertEquals(Arrays.asList("refresh", "persist", "publish:-2.0"), ports.events);
    }

    @Test
    public void unloadedPlayerChangesAndPersistsNothing() {
        FakePorts ports = new FakePorts();
        ports.loss = 2.0;

        AddDeathResult result = ClanCombatOps.recordDeath(null, ports);

        assertEquals(AddDeathResultState.NO_PLAYER, result.getState());
        assertNull(result.getPlayer());
        assertTrue(ports.events.isEmpty());
    }

    @Test
    public void persistFailureReportsErrorAndKeepsTheInMemoryState() {
        FakePorts ports = new FakePorts();
        ports.loss = 2.0;
        ports.persistError = new IllegalStateException("db down");
        FactionPlayer p = player(5.0);

        AddDeathResult result = ClanCombatOps.recordDeath(p, ports);

        assertEquals(AddDeathResultState.ERROR, result.getState());
        assertSame(p, result.getPlayer());
        assertEquals(3.0, p.getPower(), 1e-9);
    }

    /** Regression: other servers only learn a death's power loss through the redis power delta. */
    @Test
    public void publishesTheAppliedPowerDeltaNotTheConfiguredLoss() {
        FakePorts ports = new FakePorts();
        ports.loss = 5.0;
        FactionPlayer p = player(-9.0);

        ClanCombatOps.recordDeath(p, ports);

        assertEquals(Arrays.asList("persist", "publish:-1.0"), ports.events);
    }
}
