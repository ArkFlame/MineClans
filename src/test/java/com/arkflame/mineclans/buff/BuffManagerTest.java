package com.arkflame.mineclans.buff;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import com.arkflame.mineclans.modernlib.config.ConfigWrapper;

public class BuffManagerTest {

    /** buffs.enabled is false: the manager gets an empty config and must start with no buffs. */
    @Test
    public void emptyConfigStartsWithNoBuffsInsteadOfThrowing() {
        BuffManager manager = new BuffManager(new ConfigWrapper(null, new YamlConfiguration()));
        assertTrue(manager.getBuffs().isEmpty());
    }

    /** buffs.yml with an entry under custom-buffs must produce a buff, not an empty shop. */
    @Test
    public void configuredBuffsAreLoaded() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("buffs.custom-buffs.speed.display_name", "Speed");
        yaml.set("buffs.custom-buffs.speed.lore", Arrays.asList("Faster"));
        yaml.set("buffs.custom-buffs.speed.price", 5.0);
        yaml.set("buffs.custom-buffs.speed.slot", 3);
        yaml.set("buffs.custom-buffs.speed.material", "SUGAR");
        yaml.set("buffs.custom-buffs.speed.effects", Arrays.asList("SPEED,1,30"));

        BuffManager manager = new BuffManager(new ConfigWrapper(null, yaml));
        assertEquals(1, manager.getBuffs().size());
        Buff buff = manager.getBuff("speed");
        assertEquals("Speed", buff.getDisplayName());
        assertEquals(3, buff.getSlot());
    }

    /** Malformed or unknown effect strings are skipped with a null result instead of throwing at enable. */
    @Test
    public void malformedEffectStringsAreRejectedWithoutThrowing() {
        assertNull(BuffManager.parseEffect(null));
        assertNull(BuffManager.parseEffect("SPEED"));
        assertNull(BuffManager.parseEffect("SPEED,1"));
        assertNull(BuffManager.parseEffect("SPEED,one,30"));
        assertNull(BuffManager.parseEffect("NOT_A_REAL_EFFECT,1,30"));
    }
}
