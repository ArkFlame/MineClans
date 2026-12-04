package com.arkflame.mineclans.commands.subcommands;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.arkflame.mineclans.enums.Rank;

public class FactionsDisbandCommandTest {

    @Test
    public void nonLeadersAreNeverAskedToConfirmADisband() {
        assertFalse(FactionsDisbandCommand.mayAskToConfirm(true, true, Rank.COLEADER));
        assertFalse(FactionsDisbandCommand.mayAskToConfirm(true, true, Rank.MODERATOR));
        assertFalse(FactionsDisbandCommand.mayAskToConfirm(true, true, Rank.MEMBER));
        assertFalse(FactionsDisbandCommand.mayAskToConfirm(true, true, Rank.RECRUIT));
    }

    @Test
    public void playersWithoutAClanAreNotAskedToConfirm() {
        assertFalse(FactionsDisbandCommand.mayAskToConfirm(true, false, null));
    }

    @Test
    public void leaderIsAskedToConfirm() {
        assertTrue(FactionsDisbandCommand.mayAskToConfirm(true, true, Rank.LEADER));
    }

    @Test
    public void uncachedPlayerKeepsThePromptBecauseTheDisbandStillChecksRankAsync() {
        assertTrue(FactionsDisbandCommand.mayAskToConfirm(false, false, null));
    }
}
