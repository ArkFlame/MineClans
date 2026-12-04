package com.arkflame.mineclans.chat;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.Test;

import com.arkflame.mineclans.chat.ClanChatHistory.Line;

public class ClanChatHistoryTest {

    private static final UUID CLAN = UUID.fromString("10000000-0000-0000-0000-000000000001");
    private static final UUID OTHER = UUID.fromString("10000000-0000-0000-0000-000000000002");

    @Test
    public void recentReturnsTheNewestLinesOldestFirst() {
        ClanChatHistory history = new ClanChatHistory();
        for (int i = 1; i <= 5; i++) {
            history.record(CLAN, "p" + i, "*", "line " + i, 10, i);
        }
        List<Line> lines = history.recent(CLAN, 3);
        assertEquals(3, lines.size());
        assertEquals("line 3", lines.get(0).message);
        assertEquals("line 5", lines.get(2).message);
    }

    @Test
    public void capacityDropsTheOldestLines() {
        ClanChatHistory history = new ClanChatHistory();
        for (int i = 1; i <= 7; i++) {
            history.record(CLAN, "p", "", "line " + i, 4, i);
        }
        assertEquals(4, history.size(CLAN));
        List<Line> all = history.recent(CLAN, 100);
        assertEquals("line 4", all.get(0).message);
        assertEquals("line 7", all.get(3).message);
    }

    @Test
    public void clansAreKeptApart() {
        ClanChatHistory history = new ClanChatHistory();
        history.record(CLAN, "a", "", "for the clan", 10, 1);
        history.record(OTHER, "b", "", "for the other clan", 10, 2);
        assertEquals(1, history.recent(CLAN, 10).size());
        assertEquals("for the clan", history.recent(CLAN, 10).get(0).message);
        assertEquals("for the other clan", history.recent(OTHER, 10).get(0).message);
    }

    @Test
    public void unknownClanAndZeroCountGiveNothing() {
        ClanChatHistory history = new ClanChatHistory();
        assertTrue(history.recent(CLAN, 5).isEmpty());
        history.record(CLAN, "a", "", "hello", 10, 1);
        assertTrue(history.recent(CLAN, 0).isEmpty());
        assertTrue(history.recent(null, 5).isEmpty());
    }

    @Test
    public void disbandForgetsTheClan() {
        ClanChatHistory history = new ClanChatHistory();
        history.record(CLAN, "a", "", "hello", 10, 1);
        history.forget(CLAN);
        assertEquals(0, history.size(CLAN));
        assertTrue(history.recent(CLAN, 10).isEmpty());
    }

    @Test
    public void nothingIsRecordedWithoutAClanMessageOrCapacity() {
        ClanChatHistory history = new ClanChatHistory();
        history.record(null, "a", "", "no clan", 10, 1);
        history.record(CLAN, "a", "", null, 10, 1);
        history.record(CLAN, "a", "", "no room", 0, 1);
        assertEquals(0, history.size(CLAN));
        assertEquals(0, history.size(null));
    }

    @Test
    public void longMessagesAreCutSoMemoryStaysBounded() {
        ClanChatHistory history = new ClanChatHistory();
        history.record(CLAN, "a", "", repeat('x', 1000), 10, 1);
        assertEquals(ClanChatHistory.MAX_MESSAGE_CHARS, history.recent(CLAN, 1).get(0).message.length());
    }

    @Test
    public void missingSenderAndRoleBecomeEmptyText() {
        ClanChatHistory history = new ClanChatHistory();
        history.record(CLAN, null, null, "hi", 10, 1);
        Line line = history.recent(CLAN, 1).get(0);
        assertEquals("", line.sender);
        assertEquals("", line.roleSymbol);
    }

    @Test
    public void replayCountNeverExceedsWhatIsKept() {
        assertEquals(10, ClanChatHistory.replayCount(10, 30));
        assertEquals(30, ClanChatHistory.replayCount(50, 30));
        assertEquals(0, ClanChatHistory.replayCount(-4, 30));
        assertEquals(0, ClanChatHistory.replayCount(10, 0));
    }

    private static String repeat(char c, int count) {
        StringBuilder builder = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            builder.append(c);
        }
        return builder.toString();
    }
}
