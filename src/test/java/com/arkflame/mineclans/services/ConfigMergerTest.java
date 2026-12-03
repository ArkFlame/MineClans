package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

public class ConfigMergerTest {
    private static final String DEFAULTS = "# Homes feature.\n"
            + "enabled: true\n"
            + "# Seconds before a teleport.\n"
            + "warmup: 5\n"
            + "# Limits.\n"
            + "limits:\n"
            + "  # Max homes per player.\n"
            + "  max: 3\n"
            + "  # Cooldown in seconds.\n"
            + "  cooldown: 10\n"
            + "# Brand new section.\n"
            + "messages:\n"
            + "  # Shown on success.\n"
            + "  success: \"Teleported\"\n"
            + "items:\n"
            + "  - name: a\n"
            + "    amount: 1\n";

    private static YamlConfiguration yaml(String text) throws InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(text);
        return config;
    }

    @Test
    public void addsMissingTopLevelSectionWithItsCommentsAndKeepsUserValues() throws Exception {
        String user = "enabled: false\nwarmup: 9\nlimits:\n  max: 1\n  cooldown: 10\n";

        ConfigMerger.Result result = ConfigMerger.merge(user, DEFAULTS);

        assertTrue(result.changed());
        assertEquals(Arrays.asList("messages", "items"), result.added);
        assertTrue(result.text.contains("# Brand new section.\nmessages:\n  # Shown on success.\n"
                + "  success: \"Teleported\"\n"));
        YamlConfiguration merged = yaml(result.text);
        assertFalse(merged.getBoolean("enabled"));
        assertEquals(9, merged.getInt("warmup"));
        assertEquals(1, merged.getInt("limits.max"));
        assertEquals("Teleported", merged.getString("messages.success"));
        assertNotNull(merged.getList("items"));
    }

    @Test
    public void addsMissingNestedKeyUnderItsExistingSectionAtTheRightIndent() throws Exception {
        String user = "enabled: true\nwarmup: 5\nlimits:\n  max: 3\n"
                + "messages:\n  success: hi\nitems: []\n";

        ConfigMerger.Result result = ConfigMerger.merge(user, DEFAULTS);

        assertEquals(Arrays.asList("limits.cooldown"), result.added);
        assertTrue(result.text.contains("limits:\n  max: 3\n  # Cooldown in seconds.\n  cooldown: 10\nmessages:"));
        YamlConfiguration merged = yaml(result.text);
        assertEquals(10, merged.getInt("limits.cooldown"));
        assertEquals(3, merged.getInt("limits.max"));
        assertEquals("hi", merged.getString("messages.success"));
    }

    @Test
    public void neverOverwritesAUserValueThatDiffersFromTheDefault() throws Exception {
        String user = "enabled: true\nwarmup: 99\nlimits:\n  max: 50\n  cooldown: 0\n"
                + "messages:\n  success: custom text\nitems: []\n";

        ConfigMerger.Result result = ConfigMerger.merge(user, DEFAULTS);

        assertFalse(result.changed());
        assertEquals(user, result.text);
        assertEquals(99, yaml(result.text).getInt("warmup"));
    }

    @Test
    public void defaultsMergedIntoThemselvesAreUnchanged() {
        ConfigMerger.Result result = ConfigMerger.merge(DEFAULTS, DEFAULTS);

        assertFalse(result.changed());
        assertEquals(DEFAULTS, result.text);
    }

    @Test
    public void mergingTwiceIsIdempotent() throws Exception {
        String user = "enabled: true\nlimits:\n  max: 3\n";

        String once = ConfigMerger.merge(user, DEFAULTS).text;
        ConfigMerger.Result second = ConfigMerger.merge(once, DEFAULTS);

        assertFalse(second.changed());
        assertEquals(once, second.text);
    }

    @Test
    public void removedKeysComeBackExactlyAsBundled() throws Exception {
        String olderRelease = DEFAULTS.replace("  # Cooldown in seconds.\n  cooldown: 10\n", "")
                .replace("# Brand new section.\nmessages:\n  # Shown on success.\n  success: \"Teleported\"\n", "");

        ConfigMerger.Result result = ConfigMerger.merge(olderRelease, DEFAULTS);

        assertEquals(Arrays.asList("limits.cooldown", "messages"), result.added);
        assertTrue(result.text.contains("  # Cooldown in seconds.\n  cooldown: 10\n"));
        assertTrue(result.text.contains("# Brand new section.\nmessages:\n  # Shown on success.\n"
                + "  success: \"Teleported\"\n"));
        YamlConfiguration merged = yaml(result.text);
        assertEquals(10, merged.getInt("limits.cooldown"));
        assertEquals("Teleported", merged.getString("messages.success"));
    }

    @Test
    public void listItemFieldsAreNotReadAsKeys() {
        String user = "enabled: true\nwarmup: 5\nlimits:\n  max: 3\n  cooldown: 10\n"
                + "messages:\n  success: ok\nitems:\n  - name: b\n    amount: 2\n";

        ConfigMerger.Result result = ConfigMerger.merge(user, DEFAULTS);

        assertFalse(result.changed());
        assertTrue(result.skipped.isEmpty());
        assertEquals(user, result.text);
    }

    @Test
    public void inlineSectionCannotTakeChildrenSoMissingKeysAreSkipped() {
        String user = "enabled: true\nwarmup: 5\nlimits: {}\nmessages:\n  success: ok\nitems: []\n";

        ConfigMerger.Result result = ConfigMerger.merge(user, DEFAULTS);

        assertFalse(result.changed());
        assertEquals(Arrays.asList("limits.max", "limits.cooldown"), result.skipped);
        assertEquals(user, result.text);
    }

    @Test
    public void opaqueCollectionsRemovedByTheServerStayRemoved() throws Exception {
        String defaults = "custom-events:\n  diamond-rush:\n    name: \"Diamond Rush\"\nenabled: true\n";
        String emptied = "custom-events: {}\nenabled: true\n";
        String deleted = "enabled: true\n";
        java.util.Set<String> opaque = java.util.Collections.singleton("custom-events");

        ConfigMerger.Result kept = ConfigMerger.merge(emptied, defaults, opaque);
        ConfigMerger.Result absent = ConfigMerger.merge(deleted, defaults, opaque);

        assertFalse(kept.changed());
        assertEquals(emptied, kept.text);
        assertFalse(absent.changed());
        assertEquals(deleted, absent.text);
        assertTrue(ConfigMerger.merge(deleted, defaults).changed());
    }

    @Test
    public void unreadableUserFileIsReturnedUnchanged() {
        String broken = "limits: [unclosed\n";

        ConfigMerger.Result result = ConfigMerger.merge(broken, DEFAULTS);

        assertFalse(result.changed());
        assertNotNull(result.error);
        assertEquals(broken, result.text);
    }
}
