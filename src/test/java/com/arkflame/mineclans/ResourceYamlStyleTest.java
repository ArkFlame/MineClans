package com.arkflame.mineclans;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

/**
 * Readability rules for the bundled feature YAML files (not lang/, messages.yml or plugin.yml):
 * (a) {@code enabled} is the first key of the file when the file has one; (b) every key, top-level
 * or nested, has a comment line directly above it or a trailing comment.
 */
public class ResourceYamlStyleTest {
    private static final File RESOURCES = new File("src/main/resources");
    private static final Set<String> EXCLUDED = new TreeSet<>(Arrays.asList("messages.yml", "plugin.yml"));
    private static final Pattern KEY = Pattern.compile("^(\\s*)([A-Za-z0-9_.\\-]+|\"[^\"]+\"):(\\s.*|$)");

    @Test
    public void enabledIsTheFirstKeyWhenPresent() throws IOException {
        List<String> violations = new ArrayList<>();
        for (File file : featureFiles()) {
            List<String> lines = lines(file);
            boolean hasEnabled = false;
            for (String line : lines) {
                Matcher m = KEY.matcher(line);
                if (m.find() && m.group(1).isEmpty() && m.group(2).equals("enabled")) {
                    hasEnabled = true;
                    break;
                }
            }
            if (!hasEnabled) {
                continue;
            }
            String first = null;
            for (String line : lines) {
                if (isBlankOrComment(line)) {
                    continue;
                }
                Matcher m = KEY.matcher(line);
                if (m.find()) {
                    first = m.group(2);
                }
                break;
            }
            if (!"enabled".equals(first)) {
                violations.add(file.getName() + " first key is " + first);
            }
        }
        assertEquals("enabled must be the first key: " + violations, 0, violations.size());
    }

    @Test
    public void everyKeyHasAnAdjacentOrTrailingComment() throws IOException {
        List<String> missing = new ArrayList<>();
        for (File file : featureFiles()) {
            List<String> lines = lines(file);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                Matcher m = KEY.matcher(line);
                if (isBlankOrComment(line) || line.trim().startsWith("- ") || !m.find()) {
                    continue;
                }
                boolean above = i > 0 && lines.get(i - 1).trim().startsWith("#");
                boolean trailing = hasTrailingComment(m.group(3));
                if (!above && !trailing) {
                    missing.add(file.getName() + ":" + (i + 1) + " " + m.group(2));
                }
            }
        }
        assertEquals("keys without a comment: " + missing, 0, missing.size());
    }

    @Test
    public void everyFeatureFileIsNonEmptyAndHasKeys() throws IOException {
        List<File> files = featureFiles();
        assertTrue("no feature files found under " + RESOURCES.getPath(), files.size() > 20);
        for (File file : files) {
            assertTrue(file.getName() + " has no keys", lines(file).stream().anyMatch(l -> KEY.matcher(l).find()));
        }
    }

    private static boolean isBlankOrComment(String line) {
        String t = line.trim();
        return t.isEmpty() || t.startsWith("#");
    }

    /** True when the value part contains a {@code #} comment outside quotes. */
    static boolean hasTrailingComment(String value) {
        boolean inSingle = false;
        boolean inDouble = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
            } else if (c == '"' && !inSingle) {
                inDouble = !inDouble;
            } else if (c == '#' && !inSingle && !inDouble && i > 0 && Character.isWhitespace(value.charAt(i - 1))) {
                return true;
            }
        }
        return false;
    }

    private static List<String> lines(File file) throws IOException {
        return Files.readAllLines(file.toPath(), StandardCharsets.UTF_8);
    }

    private static List<File> featureFiles() {
        List<File> out = new ArrayList<>();
        File[] files = RESOURCES.listFiles((dir, name) -> name.endsWith(".yml") && !EXCLUDED.contains(name));
        if (files != null) {
            Arrays.sort(files);
            out.addAll(Arrays.asList(files));
        }
        return out;
    }
}
