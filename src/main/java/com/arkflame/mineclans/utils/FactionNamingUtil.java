package com.arkflame.mineclans.utils;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public class FactionNamingUtil {
    private static final int MIN_LENGTH = 3;
    public static final int MAX_LENGTH = 8;
    private static final Set<String> BLACKLIST = new HashSet<>();
    private static final Pattern VALID_NAME = Pattern.compile("[a-zA-Z0-9]+");

    /**
     * How a blacklisted word is matched against a name or tag (name-blacklist.match in general.yml).
     * CONTAINS blocks the word anywhere ("Model" is blocked by "mod"); WORD blocks it only as a whole
     * word delimited by non-letters and non-digits; EXACT blocks only when the whole text is the word.
     */
    public enum Match {
        CONTAINS, WORD, EXACT;

        /** Parses a config value; unknown or blank values fall back to CONTAINS, the historical rule. */
        public static Match parse(String text) {
            if (text == null) {
                return CONTAINS;
            }
            switch (text.trim().toLowerCase(Locale.ROOT)) {
                case "word":
                    return WORD;
                case "exact":
                    return EXACT;
                default:
                    return CONTAINS;
            }
        }
    }

    private static final Pattern CONTAINS_PATTERN;
    private static final Pattern WORD_PATTERN;
    private static final Pattern EXACT_PATTERN;
    private static volatile Match match = Match.CONTAINS;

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

        // Alternation for blacklisted words and their repeated characters
        StringBuilder alternation = new StringBuilder();
        for (String word : BLACKLIST) {
            if (alternation.length() > 0) {
                alternation.append("|");
            }
            alternation.append(word.charAt(0));
            for (int i = 1; i < word.length(); i++) {
                alternation.append('+').append(word.charAt(i));
            }
        }
        String words = "(?:" + alternation + ")";
        CONTAINS_PATTERN = Pattern.compile(words);
        WORD_PATTERN = Pattern.compile("(?<![\\p{L}\\p{N}])" + words + "(?![\\p{L}\\p{N}])");
        EXACT_PATTERN = Pattern.compile("\\A" + words + "\\z");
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

    /** Applies name-blacklist.match from general.yml; called at startup and on reload. */
    public static void configure(String mode) {
        match = Match.parse(mode);
    }

    public static Match currentMatch() {
        return match;
    }

    /** @return true when the text matches a blacklisted word under the configured mode, ignoring case and repeated letters */
    public static boolean isBlacklisted(String text) {
        return isBlacklisted(text, match);
    }

    /** @return true when the text matches a blacklisted word under the given mode */
    public static boolean isBlacklisted(String text, Match mode) {
        if (text == null) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        switch (mode) {
            case WORD:
                return WORD_PATTERN.matcher(lower).find();
            case EXACT:
                return EXACT_PATTERN.matcher(lower).find();
            default:
                return CONTAINS_PATTERN.matcher(lower).find();
        }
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
