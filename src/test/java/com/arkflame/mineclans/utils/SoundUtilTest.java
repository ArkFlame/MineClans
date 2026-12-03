package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

public class SoundUtilTest {
    @Test
    public void resolvesLegacyAndModernPlingNamesAgainstInstalledApi() {
        assertSame(Sound.BLOCK_NOTE_BLOCK_PLING, SoundUtil.resolve(" block_note_block_pling "));
        assertSame(Sound.BLOCK_NOTE_BLOCK_PLING, SoundUtil.resolve("BLOCK_NOTE_PLING"));
        assertSame(Sound.BLOCK_NOTE_BLOCK_PLING, SoundUtil.resolve("NOTE_PLING"));
    }

    @Test
    public void unknownNamesAreIgnoredWithoutSelectingAnUnrelatedSound() {
        assertNull(SoundUtil.resolve("not_a_sound"));
        assertNull(SoundUtil.resolve("NOT_A_SOUND"));
        assertNull(SoundUtil.resolve(null));
    }

    @Test
    public void modernNameFallsBackToLegacyNameOnOldApis() {
        assertEquals("ORB_PICKUP", SoundUtil.resolveName("ENTITY_EXPERIENCE_ORB_PICKUP",
                names("ORB_PICKUP", "CLICK")));
        assertEquals("CLICK", SoundUtil.resolveName("UI_BUTTON_CLICK", names("CLICK")));
        assertEquals("VILLAGER_NO", SoundUtil.resolveName("ENTITY_VILLAGER_NO", names("VILLAGER_NO")));
    }

    @Test
    public void legacyNameFallsBackToModernNameOnNewApis() {
        assertEquals("ENTITY_EXPERIENCE_ORB_PICKUP", SoundUtil.resolveName("ORB_PICKUP",
                names("ENTITY_EXPERIENCE_ORB_PICKUP")));
        assertEquals("ENTITY_PLAYER_LEVELUP", SoundUtil.resolveName("LEVEL_UP",
                names("ENTITY_PLAYER_LEVELUP")));
    }

    @Test
    public void exactNameWinsOverAliases() {
        assertEquals("ORB_PICKUP", SoundUtil.resolveName("ORB_PICKUP",
                names("ORB_PICKUP", "ENTITY_EXPERIENCE_ORB_PICKUP")));
    }

    @Test
    public void missingSoundsResolveToNullWithoutThrowing() {
        assertNull(SoundUtil.resolveName("ENTITY_EXPERIENCE_ORB_PICKUP", names()));
        assertNull(SoundUtil.resolveName("NOT_A_SOUND", names("CLICK", "ORB_PICKUP")));
        assertNull(SoundUtil.resolveName(null, names("CLICK")));
    }

    /**
     * Every cue in the bundled sounds.yml must have a fallback on both ends of the version range.
     * The test classpath is Bukkit 1.20.1; the legacy check uses only the oldest alias (1.8 name),
     * and the modern check uses the first name in the group (1.13+ name). Verified against the
     * Bukkit API jars for 1.8.8, 1.13.2, 1.16.5, 1.20.1, 1.21.11 and 26.3: each default below exists
     * on those versions under either its modern or its legacy name.
     */
    @Test
    public void everyBundledDefaultResolvesOnModernAndLegacyApis() throws Exception {
        ConfigurationSection sounds = YamlConfiguration.loadConfiguration(
                new InputStreamReader(SoundUtilTest.class.getResourceAsStream("/sounds.yml"), StandardCharsets.UTF_8))
                .getConfigurationSection("sounds");
        assertNotNull(sounds);
        int checked = 0;
        for (String cue : sounds.getKeys(false)) {
            String name = sounds.getConfigurationSection(cue).getString("sound");
            String[] group = SoundUtil.aliasesOf(name);
            assertTrue(cue + " uses " + name + " which has no alias group", group.length > 0);
            assertEquals(cue, name, group[0]);
            assertNotNull(cue + " " + name + " does not resolve on the test API", SoundUtil.resolve(name));
            String legacy = group[group.length - 1];
            assertEquals(cue + " has no legacy fallback", legacy, SoundUtil.resolveName(name, names(legacy)));
            assertEquals(cue + " has no modern fallback", group[0], SoundUtil.resolveName(legacy, names(group[0])));
            checked++;
        }
        assertEquals("sounds.yml cue count changed; update the table in this test", 11, checked);
    }

    @Test
    public void unknownAliasGroupIsEmpty() {
        assertEquals(0, SoundUtil.aliasesOf("NOT_A_SOUND").length);
        assertEquals(0, SoundUtil.aliasesOf(null).length);
    }

    private static Predicate<String> names(String... available) {
        Set<String> known = new HashSet<>(Arrays.asList(available));
        return known::contains;
    }
}
