package com.arkflame.mineclans.features;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

/** Characterizes the result-key to message mapping that {@code RelationsFeature.act} announces with. */
public class RelationsFeatureAnnounceTest {

    @Test
    public void acceptedRelationNamesTheRelationInLowerCase() {
        assertEquals("relations.accepted", RelationsFeature.messageKey("accepted:ALLY"));
        assertArrayEquals(new String[] {"%relation%", "ally"}, RelationsFeature.placeholders("accepted:ALLY"));
    }

    @Test
    public void requestedNamesTheTargetAndTheRelation() {
        assertEquals("relations.requested", RelationsFeature.messageKey("requested:Foxes:TRUCE"));
        assertArrayEquals(new String[] {"%faction%", "Foxes", "%relation%", "truce"},
                RelationsFeature.placeholders("requested:Foxes:TRUCE"));
    }

    @Test
    public void setNamesTheOtherClan() {
        assertEquals("relations.set", RelationsFeature.messageKey("set:Foxes"));
        assertArrayEquals(new String[] {"%faction%", "Foxes"}, RelationsFeature.placeholders("set:Foxes"));
    }

    @Test
    public void plainOutcomesUseTheirOwnKeyWithoutPlaceholders() {
        String[] plain = {"missing", "same", "no-request", "denied", "limit-ally", "limit-enemy", "already"};
        for (String result : plain) {
            assertEquals("relations." + result, RelationsFeature.messageKey(result));
            assertArrayEquals(new String[0], RelationsFeature.placeholders(result));
        }
    }

    @Test
    public void everyPlainOutcomeHasACatalogEntry() throws Exception {
        YamlConfiguration messages;
        try (InputStreamReader reader = new InputStreamReader(
                getClass().getResourceAsStream("/messages.yml"), StandardCharsets.UTF_8)) {
            messages = YamlConfiguration.loadConfiguration(reader);
        }
        String[] results = {"missing", "same", "no-request", "denied", "limit-ally", "limit-enemy", "already",
                "accepted:ALLY", "requested:X:ENEMY", "set:X"};
        for (String result : results) {
            // Feature messages are nested under "features." in messages.yml; FeatureCommand.send adds that prefix.
            String key = "features." + RelationsFeature.messageKey(result);
            assertNotNull("no catalog entry for " + key, messages.getString(key));
        }
    }
}
