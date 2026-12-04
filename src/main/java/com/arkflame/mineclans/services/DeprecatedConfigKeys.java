package com.arkflame.mineclans.services;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.bukkit.configuration.ConfigurationSection;

/**
 * Registry of config keys that were renamed or replaced and are now ignored.
 *
 * <p>{@link ConfigMerger} only adds keys, so a key removed from the bundled file stays in
 * a server's file and does nothing. This registry lets startup say so once per file. It
 * never deletes or rewrites user data, and it never copies a value to the new key: the old
 * and new keys do not always mean the same thing, so the server owner decides.
 *
 * <p>Add an entry when a key is renamed or retired. Remove an entry only after the version
 * named in {@link Entry#retiredIn} is no longer supported.
 */
public final class DeprecatedConfigKeys {

    /** One retired key in one bundled file. {@code newKey} is null when nothing replaces it. */
    public static final class Entry {
        public final String file;
        public final String oldKey;
        public final String newKey;
        /** Release or change that retired the key, as written in the changelog. */
        public final String retiredIn;
        public final String note;

        Entry(String file, String oldKey, String newKey, String retiredIn, String note) {
            this.file = file;
            this.oldKey = oldKey;
            this.newKey = newKey;
            this.retiredIn = retiredIn;
            this.note = note;
        }
    }

    /** Every retired key MineClans still knows about. Keep this list small and factual. */
    public static final List<Entry> ENTRIES = Collections.unmodifiableList(Arrays.asList(
            new Entry("holograms.yml", "distance", "max-horizontal-distance", "unreleased, after 1.2.1",
                    "Not a rename: the old key was a distance in front of the eyes (2.5), and before that the "
                            + "maximum show distance (2.0). The new key limits the distance to the chunk centre."),
            new Entry("holograms.yml", "offset", "height-offset", "unreleased, after 1.2.1",
                    "Default changed from 0.0 to 1.0 blocks above eye level. The value is not copied."),
            new Entry("extras.yml", "motd-max-length", "max-length", "unreleased, after 1.2.1",
                    "Moved to motd.yml with the other MOTD settings. Set max-length there; this value is ignored.")));

    private DeprecatedConfigKeys() {
    }

    /** Entries for one bundled file, in registry order. */
    public static List<Entry> forFile(String file) {
        List<Entry> result = new ArrayList<>();
        for (Entry entry : ENTRIES) {
            if (entry.file.equals(file)) {
                result.add(entry);
            }
        }
        return result;
    }

    /** Deprecated keys still present in {@code config} for {@code file}, in registry order. */
    public static List<Entry> presentIn(String file, ConfigurationSection config) {
        List<Entry> present = new ArrayList<>();
        if (config == null) {
            return present;
        }
        for (Entry entry : forFile(file)) {
            if (config.contains(entry.oldKey)) {
                present.add(entry);
            }
        }
        return present;
    }

    /**
     * One log line for {@code file} listing the ignored keys, or null when none are present.
     * Callers log it once per file at startup.
     */
    public static String warning(String file, ConfigurationSection config) {
        List<Entry> present = presentIn(file, config);
        if (present.isEmpty()) {
            return null;
        }
        StringBuilder message = new StringBuilder(file)
                .append(" has deprecated key(s) that MineClans ignores and does not delete: ");
        for (int i = 0; i < present.size(); i++) {
            Entry entry = present.get(i);
            if (i > 0) {
                message.append("; ");
            }
            message.append(entry.oldKey);
            message.append(entry.newKey == null ? " (no replacement)" : " (replaced by " + entry.newKey + ")");
        }
        return message.append(". Set the new keys by hand, then remove the old ones.").toString();
    }
}
