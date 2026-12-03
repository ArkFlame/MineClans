package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import com.arkflame.mineclans.tasks.BankInterestTask;

public class WarsAndBankInterestTest {

    @Test
    public void warStatusFollowsTheKillTally() {
        assertEquals("leading", WarsFeature.status(3, 1));
        assertEquals("trailing", WarsFeature.status(0, 2));
        assertEquals("tied", WarsFeature.status(4, 4));
        assertEquals("tied", WarsFeature.status(0, 0));
    }

    @Test
    public void interestCompoundsOnTheCurrentBalance() {
        assertEquals(101.0, BankInterestTask.grow(100.0, 1.0, 0.0), 1e-9);
        assertEquals(1010.0, BankInterestTask.grow(1000.0, 1.0, 0.0), 1e-9);
    }

    @Test
    public void interestIsCappedButNeverTakesMoneyAway() {
        assertEquals(150.0, BankInterestTask.grow(100.0, 50.0, 150.0), 1e-9);
        assertEquals(500.0, BankInterestTask.grow(500.0, 10.0, 400.0), 1e-9);
    }

    @Test
    public void interestIsSkippedForEmptyBanksAndZeroRates() {
        assertEquals(0.0, BankInterestTask.grow(0.0, 5.0, 0.0), 1e-9);
        assertEquals(80.0, BankInterestTask.grow(80.0, 0.0, 0.0), 1e-9);
        assertEquals(80.0, BankInterestTask.grow(80.0, -2.0, 0.0), 1e-9);
        assertEquals(80.0, BankInterestTask.grow(80.0, Double.NaN, 0.0), 1e-9);
    }

    @Test
    public void newFeatureMessagesExistInEveryCatalog() throws Exception {
        YamlConfiguration messages = load("messages.yml");
        YamlConfiguration english = load("lang/en.yml");
        YamlConfiguration spanish = load("lang/es.yml");
        String[] keys = {"war.header", "war.empty", "war.line-leading", "war.line-tied",
                "war.line-trailing", "war.no-permission", "war.usage", "war.history-usage",
                "war.history-empty", "war.history-header", "war.history-line", "war.result-won",
                "war.result-draw", "war.result-mutual", "war.end-usage", "war.end-leader-only",
                "war.end-unknown", "war.end-not-at-war", "war.end-requested", "war.ended-mutual",
                "war.ended-won", "war.ended-draw", "war.reason-kills", "war.reason-duration",
                "banklog.war-loss", "banklog.war-payout"};
        for (String key : keys) {
            assertTrue(key, messages.contains("features." + key));
            assertTrue(key, english.contains("features." + key));
            assertTrue(key, spanish.contains("features." + key));
        }
    }

    @Test
    public void featureSwitchesAreShippedDisabledOrEnabledAsDocumented() throws Exception {
        assertTrue(load("war.yml").getBoolean("enabled"));
        assertEquals(false, load("bank-interest.yml").getBoolean("enabled"));
        assertEquals(1.0, load("bank-interest.yml").getDouble("rate-percent"), 1e-9);
    }

    private YamlConfiguration load(String path) throws Exception {
        try (InputStreamReader reader = new InputStreamReader(
                getClass().getResourceAsStream("/" + path), StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(reader);
        }
    }
}
