package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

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
}
