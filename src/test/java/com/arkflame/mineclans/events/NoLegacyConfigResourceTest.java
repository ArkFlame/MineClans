package com.arkflame.mineclans.events;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.Test;

/**
 * The jar ships split per-feature files and no config.yml, so saveDefaultConfig() throws "embedded resource
 * 'config.yml' cannot be found" and aborts onEnable (seen on Folia 26.2 with events.enabled true).
 */
public class NoLegacyConfigResourceTest {

    @Test
    public void jarShipsNoConfigYml() {
        assertNull(getClass().getClassLoader().getResource("config.yml"));
    }

    @Test
    public void nothingCallsSaveDefaultConfig() throws Exception {
        assertFalse(scan(new File("src/main/java")));
    }

    private static boolean scan(File dir) throws Exception {
        File[] files = dir.listFiles();
        if (files == null) {
            return false;
        }
        for (File file : files) {
            if (file.isDirectory()) {
                if (scan(file)) {
                    return true;
                }
            } else if (file.getName().endsWith(".java")
                    && new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).contains(".saveDefaultConfig()")
                    && !file.getName().equals("ConfigWrapper.java")) {
                System.err.println("saveDefaultConfig in " + file);
                return true;
            }
        }
        return false;
    }
}
