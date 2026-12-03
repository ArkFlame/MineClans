package com.arkflame.mineclans.api.events;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.arkflame.mineclans.enums.RelationType;

public class ClanEventsTest {

    @Test
    public void relationChangeKeepsPreviousAndNewRelationAndCancelsOnRequest() {
        RelationChangeEvent event = new RelationChangeEvent(null, null, null, RelationType.NEUTRAL,
                RelationType.ENEMY);
        assertEquals(RelationType.NEUTRAL, event.getPreviousType());
        assertEquals(RelationType.ENEMY, event.getNewType());
        assertFalse(event.isCancelled());

        event.setCancelled(true);
        assertTrue(event.isCancelled());
    }

    @Test
    public void relationChangeAllowsUnknownPreviousRelation() {
        RelationChangeEvent event = new RelationChangeEvent(null, null, null, null, RelationType.ALLY);
        assertNull(event.getPreviousType());
        assertEquals(RelationType.ALLY, event.getNewType());
    }

    @Test
    public void bankTransactionReportsActionAndAmount() {
        BankTransactionEvent deposit = new BankTransactionEvent(null, null,
                BankTransactionEvent.Action.DEPOSIT, 125.5);
        assertEquals(BankTransactionEvent.Action.DEPOSIT, deposit.getAction());
        assertEquals(125.5, deposit.getAmount(), 0.0001);
        assertFalse(deposit.isCancelled());

        BankTransactionEvent withdraw = new BankTransactionEvent(null, null,
                BankTransactionEvent.Action.WITHDRAW, 10);
        assertEquals(BankTransactionEvent.Action.WITHDRAW, withdraw.getAction());
    }

    @Test
    public void homeChangeCarriesActionAndLocationForDeletes() {
        HomeChangeEvent delete = new HomeChangeEvent(null, null, HomeChangeEvent.Action.DELETE, null);
        assertEquals(HomeChangeEvent.Action.DELETE, delete.getAction());
        assertNull(delete.getLocation());

        HomeChangeEvent set = new HomeChangeEvent(null, null, HomeChangeEvent.Action.SET, null);
        assertEquals(HomeChangeEvent.Action.SET, set.getAction());
        set.setCancelled(true);
        assertTrue(set.isCancelled());
    }

    @Test
    public void renameEventKeepsOldAndNewNames() {
        FactionRenameEvent event = new FactionRenameEvent(null, null, "Old", "New");
        assertEquals("Old", event.getOldName());
        assertEquals("New", event.getNewName());
        assertFalse(event.isCancelled());
    }

    @Test
    public void levelUpAndQuestEventsAreInformationalAndImmutable() {
        ClanLevelUpEvent levelUp = new ClanLevelUpEvent(null, 3, 2, 500.0);
        assertEquals(3, levelUp.getLevel());
        assertEquals(2, levelUp.getUpgradePoints());
        assertEquals(500.0, levelUp.getMoney(), 0.0001);
        assertNull(levelUp.getFaction());

        QuestCompleteEvent quest = new QuestCompleteEvent(null, "daily_kills");
        assertEquals("daily_kills", quest.getQuestId());
        assertSame(QuestCompleteEvent.getHandlerList(), quest.getHandlers());
    }

    @Test
    public void warDeclaredExposesAttackerAndDefender() {
        WarDeclaredEvent war = new WarDeclaredEvent(null, null, null);
        assertNull(war.getActor());
        assertNull(war.getAttacker());
        assertNull(war.getDefender());
        assertSame(WarDeclaredEvent.getHandlerList(), war.getHandlers());
    }
}
