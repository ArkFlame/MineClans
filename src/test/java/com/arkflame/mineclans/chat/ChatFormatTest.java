package com.arkflame.mineclans.chat;

import static org.junit.Assert.assertEquals;

import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

public class ChatFormatTest {

    private static Map<String, String> values(String... pairs) {
        Map<String, String> map = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    @Test
    public void rendersEveryPlaceholderInOnePass() {
        String out = ChatFormat.render("{prefix}[{clan}] {role}{player}&7: &f{message}",
                values("prefix", "&d[Alliance] ", "clan", "Wolves", "role", "*", "player", "Ana",
                        "message", "hi"));
        assertEquals("&d[Alliance] [Wolves] *Ana&7: &fhi", out);
    }

    @Test
    public void playerTextIsNeverExpandedAsAPlaceholder() {
        // A player typing {clan} or {prefix} must see the text, not the clan name.
        String out = ChatFormat.render("[{clan}] {player}: {message}",
                values("clan", "Wolves", "player", "Mallory", "message", "{clan} {prefix}"));
        assertEquals("[Wolves] Mallory: {clan} {prefix}", out);
    }

    @Test
    public void unknownKeysAndBrokenBracesStayLiteral() {
        assertEquals("{nope} {} x{ y", ChatFormat.render("{nope} {} x{ y", values("clan", "A")));
    }

    @Test
    public void nullTemplateAndNullValuesAreSafe() {
        assertEquals("", ChatFormat.render(null, values()));
        assertEquals("[{clan}]", ChatFormat.render("[{clan}]", null));
    }

    @Test
    public void escapeFormatDoublesPercentSigns() {
        assertEquals("50%% off", ChatFormat.escapeFormat("50% off"));
        assertEquals("", ChatFormat.escapeFormat(null));
    }

    @Test
    public void tagWithPercentSurvivesStringFormat() {
        // The tag is escaped inside insertBeforeName, so a raw percent sign is safe.
        String format = ChatFormat.insertBeforeName("<%1$s> %2$s", "[100%] ");
        assertEquals("<[100%] Ana> hi 100%", String.format(format, "Ana", "hi 100%"));
    }

    @Test
    public void insertsClanTagAtVanillaNameSlot() {
        assertEquals("<[Wolves] %1$s> %2$s", ChatFormat.insertBeforeName("<%1$s> %2$s", "[Wolves] "));
    }

    @Test
    public void insertsBeforePlainNameSlotWhenNoPositionalIndex() {
        assertEquals("[W] %s: %s", ChatFormat.insertBeforeName("%s: %s", "[W] "));
    }

    @Test
    public void keepsFormatWhenThereIsNoNameSlotOrNoTag() {
        assertEquals("no slot here", ChatFormat.insertBeforeName("no slot here", "[W] "));
        assertEquals("<%1$s> %2$s", ChatFormat.insertBeforeName("<%1$s> %2$s", ""));
        assertEquals(null, ChatFormat.insertBeforeName(null, "[W] "));
    }
}
