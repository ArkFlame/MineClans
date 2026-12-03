package com.arkflame.mineclans.utils;

import java.util.regex.Pattern;

public class NameUtil {
    /** Compiled once; {@code String#matches} compiles the pattern on every call. */
    private static final Pattern VALID_NAME = Pattern.compile("^[A-Za-z0-9]+$");

    public static boolean isValidName(String name) {
        if (name == null) {
            return false;
        }
        // Check if the string matches the alphanumeric pattern
        if (!VALID_NAME.matcher(name).matches()) {
            return false;
        }
        // Check if the length is less than 10
        return name.length() < 10;
    }
}
