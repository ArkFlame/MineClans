package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import org.bukkit.Sound;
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

    private static Predicate<String> names(String... available) {
        Set<String> known = new HashSet<>(Arrays.asList(available));
        return known::contains;
    }
}
