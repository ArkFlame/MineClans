package com.arkflame.mineclans.utils;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public class FactionNamingUtil {
    private static final int MIN_LENGTH = 3;
    public static final int MAX_LENGTH = 8;
    private static final Set<String> BLACKLIST = new HashSet<>();
    private static final Pattern BLACKLIST_PATTERN;
    private static final Pattern VALID_NAME = Pattern.compile("[a-zA-Z0-9]+");

    static {
        // Add blacklisted names to the set
        BLACKLIST.add("pene");
        BLACKLIST.add("forro");
        BLACKLIST.add("forra");
        BLACKLIST.add("puto");
        BLACKLIST.add("puta");
        BLACKLIST.add("owner");
        BLACKLIST.add("admi");
        BLACKLIST.add("mod");
        BLACKLIST.add("helpe");
        BLACKLIST.add("builde");
        BLACKLIST.add("mitico");
        BLACKLIST.add("titan");
        BLACKLIST.add("mega");
        BLACKLIST.add("ultra");

        // Generate regex pattern for blacklisted words and their repeated characters
        StringBuilder patternBuilder = new StringBuilder();
        for (String word : BLACKLIST) {
            if (patternBuilder.length() > 0) {
                patternBuilder.append("|");
            }
            patternBuilder.append(word.charAt(0));
            for (int i = 1; i < word.length(); i++) {
                patternBuilder.append('+').append(word.charAt(i));
            }
        }
        BLACKLIST_PATTERN = Pattern.compile(".*(" + patternBuilder.toString() + ").*");
    }

    /**
     * @return true when the name only contains ASCII letters and digits
     */
    public static boolean hasValidCharacters(String name) {
        return name != null && VALID_NAME.matcher(name).matches();
    }

    public static void checkName(String name) {
        if (name == null || name.length() < MIN_LENGTH || name.length() > MAX_LENGTH
                || !VALID_NAME.matcher(name).matches()) {
            throw new IllegalArgumentException("Invalid clan name");
        }
        if (isBlacklisted(name)) {
            throw new IllegalArgumentException("Blacklisted name");
        }
    }

    /** @return true when the text contains a blacklisted word, ignoring case and repeated letters */
    public static boolean isBlacklisted(String text) {
        return text != null && BLACKLIST_PATTERN.matcher(text.toLowerCase(Locale.ROOT)).matches();
    }

    public static boolean isValidName(String name) {
        try {
            checkName(name);
            return true;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }
}
