package com.arkflame.mineclans.commands.subcommands;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import com.arkflame.mineclans.api.results.CreateResult.CreateResultState;

public class FactionsCreateCommandTest {

    @Test
    public void eachStateMapsToItsMessageKey() {
        assertEquals("already_have_faction", FactionsCreateCommand.messageKey(CreateResultState.ALREADY_HAVE_FACTION, true));
        assertEquals("faction_exists", FactionsCreateCommand.messageKey(CreateResultState.FACTION_EXISTS, true));
        assertEquals("usage", FactionsCreateCommand.messageKey(CreateResultState.NULL_NAME, true));
        assertEquals("cancelled", FactionsCreateCommand.messageKey(CreateResultState.CANCELLED, true));
        assertEquals("invalid_name", FactionsCreateCommand.messageKey(CreateResultState.INVALID_NAME, true));
        assertEquals("error", FactionsCreateCommand.messageKey(CreateResultState.ERROR, true));
    }

    @Test
    public void successWithAClanSaysSuccess() {
        assertEquals("success", FactionsCreateCommand.messageKey(CreateResultState.SUCCESS, true));
    }

    @Test
    public void successWithoutAClanIsAnErrorNotAnException() {
        // Regression: the success branch read faction.getDisplayName() without a null check, so a success with no
        // clan threw a NullPointerException and the player got no answer at all.
        assertEquals("error", FactionsCreateCommand.messageKey(CreateResultState.SUCCESS, false));
    }

    @Test
    public void missingStateFallsBackToTheErrorKey() {
        assertEquals("error", FactionsCreateCommand.messageKey(null, false));
        assertEquals("error", FactionsCreateCommand.messageKey(null, true));
    }

    @Test
    public void everyKeyReturnedExistsInTheBundledEnglishCatalog() throws Exception {
        YamlConfiguration messages;
        try (InputStreamReader reader = new InputStreamReader(
                getClass().getResourceAsStream("/messages.yml"), StandardCharsets.UTF_8)) {
            messages = YamlConfiguration.loadConfiguration(reader);
        }
        for (CreateResultState state : CreateResultState.values()) {
            for (boolean hasFaction : new boolean[] {true, false}) {
                String key = FactionsCreateCommand.messageKey(state, hasFaction);
                assertNotNull(state + " has no catalog entry", messages.getString("factions.create." + key));
                assertTrue(state + " produced an empty message", !messages.getString("factions.create." + key).isEmpty());
            }
        }
    }
}
