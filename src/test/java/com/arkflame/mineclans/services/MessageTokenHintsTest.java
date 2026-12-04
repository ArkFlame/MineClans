package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

public class MessageTokenHintsTest {

    /** A server's messages.yml as a path-to-value map. A path missing from the map is "not set in the file". */
    private static Map<String, String> serverFile(String path, String value) {
        Map<String, String> file = new HashMap<>();
        file.put(path, value);
        return file;
    }

    @Test
    public void aCustomWhoFormatWithoutTheAchievementTitleGetsOneHint() {
        Map<String, String> file = serverFile("features.who.format", "%clan%\n%members%\n%discord%");

        List<String> hints = new MessageTokenHints().newHints(file::get);

        assertEquals(1, hints.size());
        assertTrue(hints.get(0), hints.get(0).contains("features.who.format"));
        assertTrue(hints.get(0), hints.get(0).contains("%achievement_title%"));
    }

    @Test
    public void aCustomWhoFormatThatHasTheTokenGetsNoHint() {
        Map<String, String> file = serverFile("features.who.format", "%clan%\n%achievement_title%\n%members%");

        assertTrue(new MessageTokenHints().newHints(file::get).isEmpty());
    }

    @Test
    public void aServerWithoutAnOwnWhoFormatUsesTheBundledDefaultAndGetsNoHint() {
        assertTrue(new MessageTokenHints().newHints(path -> null).isEmpty());
    }

    @Test
    public void theHintIsGivenOnlyOncePerInstance() {
        MessageTokenHints hints = new MessageTokenHints();
        Map<String, String> file = serverFile("features.who.format", "%clan%");

        assertEquals(1, hints.newHints(file::get).size());
        assertTrue("a reload that still lacks the token adds no second line", hints.newHints(file::get).isEmpty());
    }

    @Test
    public void aServerValueThatHasEveryExpectedTokenGetsNoHints() {
        assertEquals(Collections.emptyList(), new MessageTokenHints().newHints(path -> "%achievement_title%"));
    }
}
