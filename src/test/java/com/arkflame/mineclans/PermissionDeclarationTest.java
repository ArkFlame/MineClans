package com.arkflame.mineclans;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.Test;

/**
 * Keeps {@code plugin.yml} permission nodes and the Java sources in step.
 *
 * <p>Every {@code "mineclans.…"} string literal under {@code src/main/java} must be declared
 * in {@code plugin.yml}, unless it is a known non-permission string. Every declared node
 * must be referenced by a literal (a trailing-dot literal such as
 * {@code "mineclans.power."} covers the tiers built from it), or be a wildcard whose
 * children are checked below. Runs from the project root, which is Maven's working directory.
 */
public class PermissionDeclarationTest {
    private static final Path PLUGIN_YML = Paths.get("src/main/resources/plugin.yml");
    private static final Path JAVA_SRC = Paths.get("src/main/java");

    private static final Pattern LITERAL = Pattern.compile("\"(mineclans\\.[A-Za-z0-9_.\\-]*)\"");
    /** A node under {@code permissions:}, indented two spaces. */
    private static final Pattern NODE_LINE = Pattern.compile("^  (mineclans[A-Za-z0-9_.\\-*]*):\\s*$");
    /** A child entry under {@code children:}, indented six spaces, e.g. {@code mineclans.admin.delete: true}. */
    private static final Pattern CHILD_LINE = Pattern.compile("^      (mineclans[A-Za-z0-9_.\\-]*):\\s*true\\s*$");

    /**
     * Literals that start with {@code mineclans.} but are not permission nodes. Each entry
     * needs a reason; a new non-permission literal must be added here, not silently allowed.
     */
    private static final Map<String, String> NOT_PERMISSIONS = new LinkedHashMap<>();
    static {
        NOT_PERMISSIONS.put("mineclans.claims",
                "Dynmap marker set id (hooks/DynmapIntegration), not a permission.");
        NOT_PERMISSIONS.put("mineclans.db",
                "SQLite default file name (providers/DatabaseSettings), not a permission.");
        NOT_PERMISSIONS.put("mineclans.force_console_output",
                "JVM system property read with Boolean.getBoolean, not a permission.");
    }

    @Test
    public void everyJavaPermissionLiteralIsDeclaredInPluginYml() throws IOException {
        Declared declared = readPluginYml();
        Set<String> literals = javaLiterals();
        assertFalse("no mineclans.* literals found under " + JAVA_SRC, literals.isEmpty());

        List<String> undeclared = new ArrayList<>();
        for (String literal : literals) {
            if (NOT_PERMISSIONS.containsKey(literal) || declared.nodes.contains(literal)) {
                continue;
            }
            // Trailing-dot literals are prefixes built at runtime, e.g. "mineclans.power." + tier.
            if (literal.endsWith(".") && declared.startsWithAny(literal)) {
                continue;
            }
            undeclared.add(literal);
        }
        assertTrue("Java literals not declared in plugin.yml: " + undeclared, undeclared.isEmpty());
    }

    @Test
    public void everyDeclaredNodeIsReferencedInJavaOrIsAWildcard() throws IOException {
        Declared declared = readPluginYml();
        Set<String> literals = javaLiterals();

        List<String> unreferenced = new ArrayList<>();
        for (String node : declared.nodes) {
            if (node.endsWith("*")) {
                continue; // wildcards are checked by wildcardsGrantEveryNodeTheyCover
            }
            if (literals.contains(node)) {
                continue;
            }
            boolean viaPrefix = false;
            for (String literal : literals) {
                if (literal.endsWith(".") && node.startsWith(literal)) {
                    viaPrefix = true;
                    break;
                }
            }
            if (!viaPrefix) {
                unreferenced.add(node);
            }
        }
        assertTrue("declared in plugin.yml but never referenced in src/main/java: " + unreferenced,
                unreferenced.isEmpty());
    }

    @Test
    public void wildcardsGrantEveryNodeTheyCover() throws IOException {
        Declared declared = readPluginYml();

        Set<String> all = new LinkedHashSet<>();
        Set<String> admin = new LinkedHashSet<>();
        for (String node : declared.nodes) {
            if (node.endsWith("*")) {
                continue;
            }
            all.add(node);
            if (node.startsWith("mineclans.admin.")) {
                admin.add(node);
            }
        }
        assertEquals("mineclans.* must grant every concrete node", all, declared.childrenOf("mineclans.*"));
        assertEquals("mineclans.admin.* must grant every admin node", admin,
                declared.childrenOf("mineclans.admin.*"));
        assertEquals("mineclans.admin must grant the admin.* nodes it guards",
                new LinkedHashSet<>(Arrays.asList("mineclans.admin.audit", "mineclans.admin.cooldown",
                        "mineclans.admin.delete")),
                declared.childrenOf("mineclans.admin"));
    }

    @Test
    public void declaredChildrenExist() throws IOException {
        Declared declared = readPluginYml();
        List<String> dangling = new ArrayList<>();
        for (Map.Entry<String, Set<String>> entry : declared.children.entrySet()) {
            for (String child : entry.getValue()) {
                if (!declared.nodes.contains(child)) {
                    dangling.add(entry.getKey() + " -> " + child);
                }
            }
        }
        assertTrue("children that are not declared nodes: " + dangling, dangling.isEmpty());
    }

    @Test
    public void lineParserReadsNodesAndChildren() {
        List<String> yml = Arrays.asList(
                "name: x",
                "permissions:",
                "  mineclans.a:",
                "    description: a",
                "    default: op",
                "  mineclans.a.*:",
                "    default: op",
                "    children:",
                "      mineclans.a.one: true",
                "  mineclans.a.one:",
                "    default: true");
        Declared parsed = Declared.parse(yml);
        assertEquals(new LinkedHashSet<>(Arrays.asList("mineclans.a", "mineclans.a.*", "mineclans.a.one")),
                parsed.nodes);
        assertEquals(Collections.singleton("mineclans.a.one"), parsed.childrenOf("mineclans.a.*"));
    }

    // ---- helpers ----

    private static Declared readPluginYml() throws IOException {
        return Declared.parse(Files.readAllLines(PLUGIN_YML, StandardCharsets.UTF_8));
    }

    private static Set<String> javaLiterals() throws IOException {
        Set<String> literals = new LinkedHashSet<>();
        try (Stream<Path> files = Files.walk(JAVA_SRC)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".java"))
                    .collect(Collectors.toList())) {
                String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
                Matcher m = LITERAL.matcher(text);
                while (m.find()) {
                    literals.add(m.group(1));
                }
            }
        }
        return literals;
    }

    /** Nodes and children read from plugin.yml by line; the file is block-style YAML. */
    private static final class Declared {
        final Set<String> nodes = new LinkedHashSet<>();
        final Map<String, Set<String>> children = new LinkedHashMap<>();

        static Declared parse(List<String> lines) {
            Declared d = new Declared();
            boolean inPermissions = false;
            String current = null;
            boolean inChildren = false;
            for (String line : lines) {
                if (line.matches("^permissions:\\s*$")) {
                    inPermissions = true;
                    continue;
                }
                if (!line.isEmpty() && !line.startsWith(" ")) {
                    inPermissions = false; // another top-level section
                    continue;
                }
                if (!inPermissions) {
                    continue;
                }
                Matcher node = NODE_LINE.matcher(line);
                if (node.matches()) {
                    current = node.group(1);
                    d.nodes.add(current);
                    inChildren = false;
                    continue;
                }
                if (line.matches("^    children:\\s*$")) {
                    inChildren = true;
                    continue;
                }
                if (line.matches("^    \\S.*")) {
                    inChildren = false;
                }
                Matcher child = CHILD_LINE.matcher(line);
                if (inChildren && current != null && child.matches()) {
                    d.children.computeIfAbsent(current, k -> new LinkedHashSet<>()).add(child.group(1));
                }
            }
            return d;
        }

        Set<String> childrenOf(String node) {
            Set<String> set = children.get(node);
            return set == null ? Collections.<String>emptySet() : set;
        }

        boolean startsWithAny(String prefix) {
            for (String node : nodes) {
                if (node.startsWith(prefix)) {
                    return true;
                }
            }
            return false;
        }
    }
}
