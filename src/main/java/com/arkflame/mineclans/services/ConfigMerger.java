package com.arkflame.mineclans.services;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/**
 * Non-destructive upgrade of an existing server YAML file from the bundled default.
 *
 * <p>Keys present in the bundled default but absent from the server file are inserted
 * as text, together with the comment lines written directly above them, so the
 * server file keeps its comments and its own values. Keys the server already has are
 * never touched, even when their value differs from the default. The merged text is
 * re-parsed and checked before it is returned: if any existing value would change, or
 * the result does not parse, the original text is returned unchanged.
 *
 * <p>Only block-style YAML mappings are merged. A section written inline (for example
 * {@code {}}) cannot take children, so its missing keys are reported as skipped.
 */
public final class ConfigMerger {
    private static final Pattern KEY_LINE =
            Pattern.compile("^(\\s*)(\"[^\"]*\"|'[^']*'|[^\\s#'\"\\-][^:]*?):(?:\\s+(.*))?$");

    private ConfigMerger() {
    }

    /** Outcome of a merge. {@code text} is the server file content after the merge. */
    public static final class Result {
        public final String text;
        /** Dotted paths that were inserted from the default. */
        public final List<String> added;
        /** Dotted paths that could not be inserted; the server file keeps no value for them. */
        public final List<String> skipped;
        /** Non-null when the merge was abandoned and {@code text} is the untouched input. */
        public final String error;

        Result(String text, List<String> added, List<String> skipped, String error) {
            this.text = text;
            this.added = Collections.unmodifiableList(added);
            this.skipped = Collections.unmodifiableList(skipped);
            this.error = error;
        }

        public boolean changed() {
            return !added.isEmpty() && error == null;
        }
    }

    public static Result merge(String userText, String defaultsText) {
        return merge(userText, defaultsText, Collections.<String>emptySet());
    }

    /**
     * Same as {@link #merge(String, String)}, but paths in {@code opaquePaths} are owned by
     * the server: they are never recursed into and never added, even when missing. Use it
     * for collections the bundled file ships as examples (for example custom events) that
     * a server may have removed on purpose.
     */
    public static Result merge(String userText, String defaultsText, Set<String> opaquePaths) {
        List<String> none = new ArrayList<>();
        if (userText == null || defaultsText == null) {
            return new Result(userText, none, none, "missing input");
        }
        YamlConfiguration user;
        YamlConfiguration defaults;
        try {
            user = parse(userText);
            defaults = parse(defaultsText);
        } catch (InvalidConfigurationException | RuntimeException error) {
            return new Result(userText, none, none, "unreadable YAML: " + error.getMessage());
        }

        List<String> missing = new ArrayList<>();
        collectMissing(defaults, user, "", opaquePaths, missing);
        if (missing.isEmpty()) {
            return new Result(userText, none, none, null);
        }

        List<String> defaultLines = lines(defaultsText);
        List<Block> defaultBlocks = scan(defaultLines);
        String text = userText;
        List<String> added = new ArrayList<>();
        List<String> skipped = new ArrayList<>();

        for (String path : missing) {
            Block source = find(defaultBlocks, path);
            if (source == null) {
                skipped.add(path);
                continue;
            }
            List<String> snippet = snippet(defaultLines, source);
            List<String> target = lines(text);
            int insertAt;
            int targetIndent;
            int dot = path.lastIndexOf('.');
            if (dot < 0) {
                while (!target.isEmpty() && target.get(target.size() - 1).trim().isEmpty()) {
                    target.remove(target.size() - 1);
                }
                if (!target.isEmpty()) {
                    target.add("");
                }
                insertAt = target.size();
                targetIndent = 0;
            } else {
                List<Block> userBlocks = scan(target);
                Block parent = find(userBlocks, path.substring(0, dot));
                if (parent == null || !parent.value.isEmpty()) {
                    skipped.add(path);
                    continue;
                }
                insertAt = parent.end + 1;
                targetIndent = childIndent(userBlocks, parent);
            }
            shift(snippet, targetIndent - source.indent);
            target.addAll(insertAt, snippet);
            text = join(target);
            added.add(path);
        }

        String verifyError = verify(user, text, added);
        if (verifyError != null) {
            List<String> all = new ArrayList<>(missing);
            return new Result(userText, new ArrayList<>(), all, verifyError);
        }
        return new Result(text, added, skipped, null);
    }

    private static String verify(YamlConfiguration user, String text, List<String> added) {
        YamlConfiguration merged;
        try {
            merged = parse(text);
        } catch (InvalidConfigurationException | RuntimeException error) {
            return "merged file does not parse: " + error.getMessage();
        }
        for (String key : user.getKeys(true)) {
            if (user.isConfigurationSection(key)) {
                continue;
            }
            if (!Objects.equals(user.get(key), merged.get(key))) {
                return "merge would change existing value at " + key;
            }
        }
        for (String path : added) {
            if (!merged.contains(path)) {
                return "merged file lacks " + path;
            }
        }
        return null;
    }

    private static void collectMissing(ConfigurationSection defaults, ConfigurationSection user, String prefix,
            Set<String> opaquePaths, List<String> missing) {
        Set<String> present = new HashSet<>(user.getKeys(false));
        for (String key : defaults.getKeys(false)) {
            String path = prefix + key;
            if (opaquePaths.contains(path)) {
                continue;
            }
            if (!present.contains(key)) {
                missing.add(path);
            } else if (defaults.isConfigurationSection(key) && user.isConfigurationSection(key)) {
                collectMissing(defaults.getConfigurationSection(key), user.getConfigurationSection(key),
                        path + ".", opaquePaths, missing);
            }
        }
    }

    private static int childIndent(List<Block> blocks, Block parent) {
        for (Block block : blocks) {
            if (block.keyLine > parent.keyLine && block.keyLine <= parent.end && block.indent > parent.indent) {
                return block.indent;
            }
        }
        return parent.indent + 2;
    }

    /** The key line, the comment lines directly above it, and the whole block below it. */
    private static List<String> snippet(List<String> lines, Block block) {
        int start = block.keyLine;
        while (start > 0 && lines.get(start - 1).trim().startsWith("#")) {
            start--;
        }
        return new ArrayList<>(lines.subList(start, block.end + 1));
    }

    private static void shift(List<String> snippet, int delta) {
        if (delta == 0) {
            return;
        }
        for (int i = 0; i < snippet.size(); i++) {
            String line = snippet.get(i);
            if (line.trim().isEmpty()) {
                continue;
            }
            if (delta > 0) {
                snippet.set(i, spaces(delta) + line);
            } else {
                int remove = Math.min(-delta, indentOf(line));
                snippet.set(i, line.substring(remove));
            }
        }
    }

    private static final class Block {
        final String path;
        final int keyLine;
        final int indent;
        final String value;
        int end;

        Block(String path, int keyLine, int indent, String value) {
            this.path = path;
            this.keyLine = keyLine;
            this.indent = indent;
            this.value = value;
        }
    }

    private static Block find(List<Block> blocks, String path) {
        for (Block block : blocks) {
            if (block.path.equals(path)) {
                return block;
            }
        }
        return null;
    }

    /** Maps every mapping key line to its dotted path, skipping list items and block scalars. */
    private static List<Block> scan(List<String> lines) {
        List<Block> blocks = new ArrayList<>();
        List<Object[]> stack = new ArrayList<>();
        int skipIndent = -1;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int indent = indentOf(line);
            if (skipIndent >= 0) {
                if (indent > skipIndent) {
                    continue;
                }
                skipIndent = -1;
            }
            if (trimmed.startsWith("-")) {
                skipIndent = indent;
                continue;
            }
            Matcher matcher = KEY_LINE.matcher(line);
            if (!matcher.matches()) {
                continue;
            }
            while (!stack.isEmpty() && (Integer) stack.get(stack.size() - 1)[0] >= indent) {
                stack.remove(stack.size() - 1);
            }
            String key = unquote(matcher.group(2).trim());
            String value = matcher.group(3) == null ? "" : matcher.group(3).trim();
            if (value.startsWith("#")) {
                value = "";
            }
            StringBuilder path = new StringBuilder();
            for (Object[] entry : stack) {
                path.append((String) entry[1]).append('.');
            }
            path.append(key);
            Block block = new Block(path.toString(), i, indent, value);
            block.end = contentEnd(lines, block);
            blocks.add(block);
            stack.add(new Object[] { indent, key });
            if (value.startsWith("|") || value.startsWith(">")) {
                skipIndent = indent;
            }
        }
        return blocks;
    }

    private static int contentEnd(List<String> lines, Block block) {
        int last = block.keyLine;
        for (int j = block.keyLine + 1; j < lines.size(); j++) {
            String line = lines.get(j);
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int indent = indentOf(line);
            if (trimmed.startsWith("#")) {
                if (indent > block.indent) {
                    last = j;
                }
                continue;
            }
            if (indent <= block.indent) {
                break;
            }
            last = j;
        }
        return last;
    }

    private static YamlConfiguration parse(String text) throws InvalidConfigurationException {
        YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(text);
        return config;
    }

    private static List<String> lines(String text) {
        List<String> lines = new ArrayList<>();
        if (text.isEmpty()) {
            return lines;
        }
        String[] parts = text.split("\r?\n", -1);
        int count = parts.length;
        if (text.endsWith("\n") && parts[count - 1].isEmpty()) {
            count--;
        }
        for (int i = 0; i < count; i++) {
            lines.add(parts[i]);
        }
        return lines;
    }

    private static String join(List<String> lines) {
        return String.join("\n", lines) + "\n";
    }

    private static int indentOf(String line) {
        int count = 0;
        while (count < line.length() && line.charAt(count) == ' ') {
            count++;
        }
        return count;
    }

    private static String spaces(int count) {
        StringBuilder builder = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            builder.append(' ');
        }
        return builder.toString();
    }

    private static String unquote(String key) {
        if (key.length() >= 2 && (key.charAt(0) == '"' || key.charAt(0) == '\'')
                && key.charAt(key.length() - 1) == key.charAt(0)) {
            return key.substring(1, key.length() - 1);
        }
        return key;
    }
}
