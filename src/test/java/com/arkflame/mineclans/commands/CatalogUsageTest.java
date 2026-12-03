package com.arkflame.mineclans.commands;

import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/**
 * Usage strings in every catalog must use {@code <required>} and {@code [optional]} brackets in balanced pairs and
 * must never contain the literal placeholder {@code [args]}, which would reach players as text.
 */
public class CatalogUsageTest {
    private static final String[] CATALOGS = {
        "src/main/resources/messages.yml",
        "src/main/resources/lang/en.yml",
        "src/main/resources/lang/es.yml"
    };

    @Test
    public void usageLinesHaveBalancedBrackets() throws IOException {
        List<String> problems = new ArrayList<>();
        for (String catalog : CATALOGS) {
            for (String line : usageLines(catalog)) {
                String text = line.substring(line.indexOf(':') + 1);
                if (!balanced(text, '<', '>') || !balanced(text, '[', ']')) {
                    problems.add(catalog + ": " + line.trim());
                }
                if (text.contains("[args]") || text.contains("<args>")) {
                    problems.add(catalog + " has a literal args placeholder: " + line.trim());
                }
            }
        }
        assertTrue("unbalanced usage strings: " + problems, problems.isEmpty());
    }

    /** Usage catalog entries are the lines whose key is {@code usage} or ends in {@code -usage}. */
    @Test
    public void usageLinesExist() throws IOException {
        for (String catalog : CATALOGS) {
            assertTrue(catalog + " has no usage lines", !usageLines(catalog).isEmpty());
        }
    }

    private static List<String> usageLines(String catalog) throws IOException {
        Path path = Paths.get(catalog);
        List<String> out = new ArrayList<>();
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            String key = line.trim();
            int colon = key.indexOf(':');
            if (colon <= 0 || !key.contains("\"")) {
                continue;
            }
            String name = key.substring(0, colon);
            if (name.equals("usage") || name.endsWith("-usage")) {
                out.add(line);
            }
        }
        return out;
    }

    private static boolean balanced(String text, char open, char close) {
        int depth = 0;
        for (char c : text.toCharArray()) {
            if (c == open) {
                depth++;
            } else if (c == close) {
                depth--;
                if (depth < 0) {
                    return false;
                }
            }
        }
        return depth == 0;
    }
}
