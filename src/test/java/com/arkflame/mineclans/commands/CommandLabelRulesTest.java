package com.arkflame.mineclans.commands;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

public class CommandLabelRulesTest {
    private static final List<String> DECLARED = Arrays.asList("mineclans", "f", "c", "clans", "clan", "guilds",
            "guild", "factions");

    @Test
    public void absentConfigKeepsEveryDeclaredLabelAndShowsF() {
        CommandLabelRules.Resolution r = CommandLabelRules.resolve(DECLARED, null, null);
        assertEquals(DECLARED, r.keep());
        assertTrue(r.remove().isEmpty());
        assertEquals("f", r.primary());
        assertTrue(r.warnings().isEmpty());
    }

    @Test
    public void disablingFLeavesTheNextLabelAsThePrimaryOne() {
        CommandLabelRules.Resolution r = CommandLabelRules.resolve(DECLARED, null, Collections.singletonList("f"));
        assertEquals(Collections.singletonList("f"), r.remove());
        assertEquals("c", r.primary());
        assertTrue(!r.keep().contains("f"));
    }

    @Test
    public void onlyClansRemainsWhenEveryOtherShortLabelIsDisabled() {
        List<String> disabled = Arrays.asList("mineclans", "f", "c", "clan", "guilds", "guild", "factions");
        CommandLabelRules.Resolution r = CommandLabelRules.resolve(DECLARED, null, disabled);
        assertEquals(Collections.singletonList("clans"), r.keep());
        assertEquals("clans", r.primary());
    }

    @Test
    public void labelsListNarrowsWhatStaysAndKeepsItsOrder() {
        CommandLabelRules.Resolution r = CommandLabelRules.resolve(DECLARED,
                Arrays.asList("clans", "f", "mineclans"), null);
        assertEquals(Arrays.asList("clans", "f", "mineclans"), r.keep());
        assertEquals(Arrays.asList("c", "clan", "guilds", "guild", "factions"), r.remove());
        assertEquals("clans", r.primary());
    }

    @Test
    public void unknownLabelsAreReportedAndIgnoredAndCaseDoesNotMatter() {
        CommandLabelRules.Resolution r = CommandLabelRules.resolve(DECLARED,
                Arrays.asList(" CLANS ", "nope", ""), Arrays.asList("Nope"));
        assertEquals(Collections.singletonList("clans"), r.keep());
        assertEquals(2, r.warnings().size());
    }

    @Test
    public void emptyingEverythingKeepsTheCommandNameSoThePluginStaysUsable() {
        CommandLabelRules.Resolution r = CommandLabelRules.resolve(DECLARED, null, DECLARED);
        assertEquals(Collections.singletonList("mineclans"), r.keep());
        assertEquals("mineclans", r.primary());
        assertTrue(r.warnings().get(0).contains("mineclans"));
    }

    @Test
    public void primaryNeverFallsBackToAnEmptyLabel() {
        assertEquals("f", CommandLabelRules.primary(Collections.<String>emptyList()));
        assertEquals("clans", CommandLabelRules.primary(Arrays.asList("mineclans", "clans")));
    }
}
