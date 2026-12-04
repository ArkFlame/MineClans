package com.arkflame.mineclans.commands;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Pure rules for which command labels stay registered (commands.yml {@code labels} and {@code disable-labels}) and
 * which label help and usage text shows first. No server types, so the rules run in plain unit tests.
 *
 * <p>The declared labels come from plugin.yml: the command name and its aliases. Bukkit only routes labels that
 * plugin.yml declares, so {@code labels} can narrow that list but never add to it.
 */
public final class CommandLabelRules {
    /** The command name. It is never the usage label while another short label remains. */
    public static final String COMMAND_NAME = "mineclans";

    /** The label used when nothing else is known, as in the older text. */
    public static final String FALLBACK_LABEL = "f";

    private CommandLabelRules() {
    }

    /** The result of resolving commands.yml against the declared labels. */
    public static final class Resolution {
        private final List<String> keep;
        private final List<String> remove;
        private final String primary;
        private final List<String> warnings;

        Resolution(List<String> keep, List<String> remove, String primary, List<String> warnings) {
            this.keep = Collections.unmodifiableList(keep);
            this.remove = Collections.unmodifiableList(remove);
            this.primary = primary;
            this.warnings = Collections.unmodifiableList(warnings);
        }

        /** Labels that stay registered, in configured order. */
        public List<String> keep() {
            return keep;
        }

        /** Declared labels to unregister at startup. */
        public List<String> remove() {
            return remove;
        }

        /** The first remaining label, used in help and usage text. */
        public String primary() {
            return primary;
        }

        /** Configured labels that plugin.yml does not declare, and fallbacks that were applied. */
        public List<String> warnings() {
            return warnings;
        }
    }

    /**
     * Resolves the labels. {@code configuredLabels} is the {@code labels} list (absent or empty means every declared
     * label), and {@code configuredDisabled} is the {@code disable-labels} list (absent means none). Entries are
     * trimmed and lower-cased, blanks and duplicates are dropped. Undeclared labels are reported and ignored. If
     * nothing would remain, the command name is kept so the server always has a way to run the plugin.
     */
    public static Resolution resolve(Collection<String> declared, Object configuredLabels, Object configuredDisabled) {
        List<String> declaredLabels = normalize(declared);
        List<String> warnings = new ArrayList<>();
        List<String> wanted = normalizeConfigured(configuredLabels);
        if (wanted.isEmpty()) {
            wanted = declaredLabels;
        }
        List<String> disabled = normalizeConfigured(configuredDisabled);
        List<String> keep = new ArrayList<>();
        for (String label : wanted) {
            if (!declaredLabels.contains(label)) {
                warnings.add("commands.yml: '" + label + "' is not a label in plugin.yml and was ignored");
            } else if (!disabled.contains(label) && !keep.contains(label)) {
                keep.add(label);
            }
        }
        for (String label : disabled) {
            if (!declaredLabels.contains(label)) {
                warnings.add("commands.yml: disable-labels '" + label + "' is not a label in plugin.yml");
            }
        }
        if (keep.isEmpty()) {
            String fallback = declaredLabels.contains(COMMAND_NAME) ? COMMAND_NAME
                    : (declaredLabels.isEmpty() ? null : declaredLabels.get(0));
            if (fallback != null) {
                keep.add(fallback);
                warnings.add("commands.yml: no label would remain, so '" + fallback + "' stays registered");
            }
        }
        List<String> remove = new ArrayList<>();
        for (String label : declaredLabels) {
            if (!keep.contains(label)) {
                remove.add(label);
            }
        }
        return new Resolution(keep, remove, primary(keep), warnings);
    }

    /**
     * The label help and usage text show: the first kept label that is not the command name, else the first kept
     * label, else {@link #FALLBACK_LABEL}.
     */
    public static String primary(List<String> keep) {
        for (String label : keep) {
            if (!COMMAND_NAME.equals(label)) {
                return label;
            }
        }
        return keep.isEmpty() ? FALLBACK_LABEL : keep.get(0);
    }

    private static List<String> normalize(Collection<String> labels) {
        List<String> out = new ArrayList<>();
        for (String label : labels) {
            String word = label == null ? "" : label.trim().toLowerCase(Locale.ROOT);
            if (!word.isEmpty() && !out.contains(word)) {
                out.add(word);
            }
        }
        return out;
    }

    private static List<String> normalizeConfigured(Object configured) {
        if (!(configured instanceof Collection)) {
            return Collections.emptyList();
        }
        List<String> out = new ArrayList<>();
        for (Object entry : (Collection<?>) configured) {
            if (entry != null) {
                out.addAll(normalize(Arrays.asList(String.valueOf(entry))));
            }
        }
        return out;
    }
}
