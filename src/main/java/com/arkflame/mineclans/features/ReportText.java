package com.arkflame.mineclans.features;

/** Looks up a translated report line by its key, filling {@code %placeholder%} pairs in order. */
public interface ReportText {

    String text(String key, String... replacements);
}
