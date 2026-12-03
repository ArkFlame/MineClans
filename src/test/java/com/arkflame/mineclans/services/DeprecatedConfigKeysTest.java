package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class DeprecatedConfigKeysTest {
    @Rule
    public TemporaryFolder temp = new TemporaryFolder();

    private YamlConfiguration load(String yaml) throws IOException {
        File file = temp.newFile();
        Files.write(file.toPath(), yaml.getBytes(StandardCharsets.UTF_8));
        return YamlConfiguration.loadConfiguration(file);
    }

    @Test
    public void reportsEveryRetiredKeyStillPresentAndNothingElse() throws IOException {
        YamlConfiguration config = load(
                "enabled: true\n"
                + "distance: 2.5\n"
                + "offset: 0.0\n"
                + "height-offset: 1.0\n");
        List<DeprecatedConfigKeys.Entry> present = DeprecatedConfigKeys.presentIn("holograms.yml", config);
        assertEquals(2, present.size());
        assertEquals("distance", present.get(0).oldKey);
        assertEquals("offset", present.get(1).oldKey);
    }

    @Test
    public void oneWarningPerFileListsTheIgnoredKeys() throws IOException {
        YamlConfiguration config = load("distance: 2.5\noffset: 0.0\n");
        String message = DeprecatedConfigKeys.warning("holograms.yml", config);
        assertTrue(message, message.startsWith("holograms.yml has deprecated key(s)"));
        assertTrue(message, message.contains("distance (replaced by max-horizontal-distance)"));
        assertTrue(message, message.contains("offset (replaced by height-offset)"));
        assertTrue("must say nothing is deleted", message.contains("does not delete"));
    }

    @Test
    public void cleanFileProducesNoWarning() throws IOException {
        YamlConfiguration config = load("enabled: true\nheight-offset: 1.0\nmax-horizontal-distance: 12.0\n");
        assertNull(DeprecatedConfigKeys.warning("holograms.yml", config));
        assertTrue(DeprecatedConfigKeys.presentIn("holograms.yml", config).isEmpty());
    }

    @Test
    public void registryIsScopedToItsFile() throws IOException {
        YamlConfiguration config = load("distance: 2.5\n");
        assertNull("a file with no registry entries never warns", DeprecatedConfigKeys.warning("chat.yml", config));
    }

    @Test
    public void warningDoesNotChangeTheFileOnDisk() throws IOException {
        File file = temp.newFile("holograms.yml");
        String original = "enabled: true\ndistance: 2.5\n";
        Files.write(file.toPath(), original.getBytes(StandardCharsets.UTF_8));
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        assertFalse(DeprecatedConfigKeys.warning("holograms.yml", config) == null);
        String after = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        assertEquals("the registry is read-only", original, after);
    }

    @Test
    public void everyEntryNamesARetirementVersionAndAFile() {
        for (DeprecatedConfigKeys.Entry entry : DeprecatedConfigKeys.ENTRIES) {
            assertFalse(entry.file.isEmpty());
            assertFalse(entry.retiredIn.isEmpty());
            assertFalse(entry.oldKey.equals(entry.newKey));
        }
    }
}
