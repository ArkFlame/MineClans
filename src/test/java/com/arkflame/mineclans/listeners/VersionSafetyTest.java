package com.arkflame.mineclans.listeners;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.Test;

/**
 * The plugin must load on 1.8, where several 1.9+ and 1.13+ Bukkit types do not exist. A listener class that names
 * one of them in a signature, import or direct call fails at load or on the first event, so these sources are kept
 * free of them. Optional types are reached only through reflection or a class-existence check.
 */
public class VersionSafetyTest {

    private static final Path LISTENERS = Paths.get("src/main/java/com/arkflame/mineclans/listeners");

    /**
     * Direct uses of types and members that do not exist on 1.8. Reflective lookups by string name are the intended
     * way to reach them, so those lines do not match.
     */
    private static final String[] POST_18_REFERENCES = {
            "import org.bukkit.block.data",
            "import org.bukkit.Particle",
            "instanceof org.bukkit.block.data",
            "instanceof Particle",
            ".getBlockData(",
            "Material.KELP",
            "Material.TURTLE_EGG",
            "EntityType.RAVAGER",
            "EntityType.TURTLE",
    };

    /**
     * Listeners that exist only on 1.13+. MineClans loads each one only after probing for its event class, so the
     * file may name post-1.8 types. Every other listener source must stay 1.8-clean.
     */
    private static final List<String> MODERN_ONLY_LISTENERS = java.util.Arrays.asList(
            "StructureGrowthListener.java");

    /**
     * Listeners that name a 1.11+ or 1.14+ member, registered only after a reflection or class probe in MineClans:
     * ProjectileHitEvent#getHitBlock (1.11+) and PlayerTakeLecternBookEvent (1.14+). They are kept out of the 1.8 scan.
     */
    private static final List<String> PROBED_LISTENERS = java.util.Arrays.asList(
            "ProjectileProtectionListener.java",
            "LecternProtectionListener.java");

    @Test
    public void listenerSourcesDoNotReferenceTypesMissingOn18() throws IOException {
        List<String> offenders = Files.walk(LISTENERS)
                .filter(path -> path.toString().endsWith(".java"))
                .filter(path -> !MODERN_ONLY_LISTENERS.contains(path.getFileName().toString()))
                .filter(path -> !PROBED_LISTENERS.contains(path.getFileName().toString()))
                .flatMap(VersionSafetyTest::offendingLines)
                .collect(Collectors.toList());
        assertTrue("1.8-unsafe references: " + offenders, offenders.isEmpty());
    }

    @Test
    public void modernOnlyListenersAreTheOnlyOnesNamingStructureGrowEvent() throws IOException {
        List<String> users = Files.walk(LISTENERS)
                .filter(path -> path.toString().endsWith(".java"))
                .filter(path -> {
                    try {
                        return Files.readAllLines(path, StandardCharsets.UTF_8).stream()
                                .anyMatch(line -> line.contains("StructureGrowEvent"));
                    } catch (IOException e) {
                        throw new IllegalStateException(e);
                    }
                })
                .map(path -> path.getFileName().toString())
                .collect(Collectors.toList());
        assertEquals("StructureGrowEvent must stay behind the 1.13+ probe", MODERN_ONLY_LISTENERS, users);
    }

    private static Stream<String> offendingLines(Path file) {
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            return lines.stream()
                    .filter(line -> !line.trim().startsWith("*") && !line.trim().startsWith("//"))
                    .filter(line -> anyMatch(line))
                    .map(line -> file.getFileName() + ": " + line.trim());
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean anyMatch(String line) {
        for (String reference : POST_18_REFERENCES) {
            if (line.contains(reference)) {
                return true;
            }
        }
        return false;
    }
}
