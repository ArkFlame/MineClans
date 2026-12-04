package com.arkflame.mineclans.events;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BloodbathSettingsTest {

    @Test
    public void defaultsMatchTheDocumentedValues() {
        BloodbathSettings s = BloodbathSettings.defaults();
        assertEquals(100.0, s.getRevealRadius(), 1e-9);
        assertFalse(s.isRevealAll());
        assertFalse(s.isAlliesCount());
        assertEquals(20, s.getUpdateTicks());
        assertEquals(60000L, s.getRepeatCooldownMillis());
    }

    @Test
    public void nonsenseValuesFallBackOrClamp() {
        BloodbathSettings s = new BloodbathSettings(-5, true, true, 0, -1);
        assertEquals(BloodbathSettings.DEFAULT_REVEAL_RADIUS, s.getRevealRadius(), 1e-9);
        assertEquals(BloodbathSettings.DEFAULT_UPDATE_TICKS, s.getUpdateTicks());
        assertEquals(0, s.getRepeatCooldownSeconds());
        assertTrue(s.isRevealAll());
        assertTrue(s.isAlliesCount());
        BloodbathSettings big = new BloodbathSettings(5000, false, false, 999, 99999);
        assertEquals(1000.0, big.getRevealRadius(), 1e-9);
        assertEquals(200, big.getUpdateTicks());
        assertEquals(3600, big.getRepeatCooldownSeconds());
    }

    @Test
    public void bloodbathPresetIsMarkedOnlyWhenSettingsExist() {
        EventConfig plain = new EventConfig("n", "d", null, null, 0);
        EventConfig bloody = new EventConfig("n", "d", null, null, 0, BloodbathSettings.defaults());
        assertFalse(plain.isBloodbath());
        assertTrue(bloody.isBloodbath());
    }
}
