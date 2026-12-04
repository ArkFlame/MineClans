package com.arkflame.mineclans.events;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.io.StringReader;
import java.util.Map;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

/**
 * The timer thread reads the event table while reload() replaces it. The table must be an immutable snapshot, so a
 * reader never sees a map that is being filled or mutated.
 */
public class ClanEventManagerParseTest {

    private static final String EVENTS = "events:\n"
            + "  enabled: true\n"
            + "  custom-events:\n"
            + "    alpha:\n"
            + "      name: Alpha\n"
            + "      description: first\n"
            + "      objectives:\n"
            + "        block_mine: 5\n"
            + "        not_a_real_objective: 3\n"
            + "      rewards:\n"
            + "        deposit: 100\n"
            + "        commands: []\n";

    private static Map<String, EventConfig> parse(String yaml) throws Exception {
        return ClanEventManager.parse(YamlConfiguration.loadConfiguration(new StringReader(yaml)));
    }

    @Test
    public void parsedTableHoldsTheConfiguredEvent() throws Exception {
        Map<String, EventConfig> table = parse(EVENTS);
        EventConfig alpha = table.get("alpha");
        assertNotNull(alpha);
        assertEquals("Alpha", alpha.getName());
        assertEquals(100, alpha.getDeposit());
        assertEquals(1, table.size());
    }

    @Test(expected = UnsupportedOperationException.class)
    public void publishedTableCannotBeMutatedByAReader() throws Exception {
        // A reader on the timer thread must not be able to change the shared table under another reader.
        parse(EVENTS).put("intruder", null);
    }

    @Test
    public void disabledEventsParseToAnEmptyTable() throws Exception {
        assertEquals(0, parse("events:\n  enabled: false\n").size());
    }
}
