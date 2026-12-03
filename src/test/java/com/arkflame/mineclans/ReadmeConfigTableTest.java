package com.arkflame.mineclans;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.Test;

/**
 * Keeps README's "Configuration files" table honest against the bundled
 * resources: every bundled YAML file is listed, every listed file exists, and
 * every {@code enabled:} value the table names matches the top-level key in the
 * matching file. Runs from the project root, which is Maven's working directory.
 */
public class ReadmeConfigTableTest {
    private static final File README = new File("README.md");
    private static final File RESOURCES = new File("src/main/resources");
    private static final String SECTION_START = "## Configuration files";
    private static final String SECTION_END = "## Placeholders";

    /** A backticked YAML path such as {@code bank.yml} or {@code lang/en.yml}. */
    private static final Pattern FILE_TOKEN = Pattern.compile("`([A-Za-z0-9_./-]+\\.yml)`");
    /** An {@code enabled: true} or {@code enabled: false} mention inside the toggle cell. */
    private static final Pattern ENABLED_TOKEN = Pattern.compile("enabled: (true|false)");
    /** The top-level switch: {@code enabled:} at column zero, with an optional trailing comment. */
    private static final Pattern TOP_LEVEL_ENABLED = Pattern.compile("(?m)^enabled:\\s*(true|false)\\s*(#.*)?$");

    @Test
    public void everyBundledYamlFileIsListedInTheReadmeTable() throws IOException {
        Map<String, String> rows = configTableRows();
        TreeSet<String> bundled = bundledYamlFiles();
        assertFalse("no bundled YAML files found under " + RESOURCES.getPath(), bundled.isEmpty());
        assertFalse("no configuration rows found between '" + SECTION_START + "' and '" + SECTION_END + "'",
                rows.isEmpty());

        List<String> missing = new ArrayList<>();
        for (String file : bundled) {
            if (!rows.containsKey(file)) {
                missing.add(file);
            }
        }
        assertTrue("bundled files missing from the README configuration table: " + missing, missing.isEmpty());
    }

    @Test
    public void everyFileNamedInTheReadmeTableExistsInTheJar() throws IOException {
        TreeSet<String> bundled = bundledYamlFiles();
        List<String> unknown = new ArrayList<>();
        for (String file : configTableRows().keySet()) {
            if (!bundled.contains(file)) {
                unknown.add(file);
            }
        }
        assertTrue("README lists files that are not bundled: " + unknown, unknown.isEmpty());
    }

    @Test
    public void everyEnabledKeyNamedInTheTableExistsInTheMatchingFile() throws IOException {
        Map<String, String> rows = configTableRows();
        List<String> problems = new ArrayList<>();
        int checked = 0;
        for (Map.Entry<String, String> row : rows.entrySet()) {
            Matcher toggle = ENABLED_TOKEN.matcher(row.getValue());
            if (!toggle.find()) {
                continue;
            }
            boolean readmeValue = Boolean.parseBoolean(toggle.group(1));
            String text = read(new File(RESOURCES, row.getKey()));
            Matcher topLevel = TOP_LEVEL_ENABLED.matcher(text);
            if (!topLevel.find()) {
                problems.add(row.getKey() + ": README names 'enabled:' but the file has no top-level enabled key");
                continue;
            }
            checked++;
            boolean fileValue = Boolean.parseBoolean(topLevel.group(1));
            if (fileValue != readmeValue) {
                problems.add(row.getKey() + ": README says enabled: " + readmeValue
                        + " but the bundled file says " + fileValue);
            }
        }
        assertTrue("README enabled toggles are out of step with the bundled files: " + problems, problems.isEmpty());
        assertTrue("expected the table to name at least one enabled toggle", checked > 0);
    }

    @Test
    public void everyBundledFileWithAnEnabledSwitchHasItsToggleInTheTable() throws IOException {
        Map<String, String> rows = configTableRows();
        List<String> silent = new ArrayList<>();
        for (String file : bundledYamlFiles()) {
            if (!TOP_LEVEL_ENABLED.matcher(read(new File(RESOURCES, file))).find()) {
                continue;
            }
            String cell = rows.get(file);
            if (cell == null || !ENABLED_TOKEN.matcher(cell).find()) {
                silent.add(file);
            }
        }
        assertEquals("files with an enabled switch whose table row does not name it", "[]", silent.toString());
    }

    /** Maps each file named in the configuration table to its "enabled" toggle cell text. */
    private static Map<String, String> configTableRows() throws IOException {
        Map<String, String> rows = new LinkedHashMap<>();
        boolean inSection = false;
        for (String line : Files.readAllLines(README.toPath(), StandardCharsets.UTF_8)) {
            if (line.startsWith(SECTION_START)) {
                inSection = true;
                continue;
            }
            if (line.startsWith(SECTION_END)) {
                break;
            }
            if (!inSection || !line.startsWith("| `")) {
                continue;
            }
            String[] cells = line.split("\\|");
            if (cells.length < 4) {
                continue;
            }
            Matcher files = FILE_TOKEN.matcher(cells[1]);
            while (files.find()) {
                rows.put(files.group(1), cells[3]);
            }
        }
        return rows;
    }

    /** Every {@code .yml} under the bundled resources, as a path relative to that folder. */
    private static TreeSet<String> bundledYamlFiles() throws IOException {
        Path root = RESOURCES.toPath();
        TreeSet<String> files = new TreeSet<>();
        try (Stream<Path> walk = Files.walk(root)) {
            for (Path path : walk.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".yml"))
                    .collect(Collectors.toList())) {
                files.add(root.relativize(path).toString().replace(File.separatorChar, '/'));
            }
        }
        return files;
    }

    private static String read(File file) {
        try {
            return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            fail("cannot read " + file.getPath() + ": " + exception.getMessage());
            return "";
        }
    }
}
