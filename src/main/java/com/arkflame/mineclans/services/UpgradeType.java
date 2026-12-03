package com.arkflame.mineclans.services;

import java.util.Locale;

public enum UpgradeType {
    MEMBER_CAP("Member Cap", "NAME_TAG"),
    POWER_CAP("Power Cap", "BLAZE_POWDER"),
    CHEST_PAGES("Chest Pages", "CHEST"),
    HOME_SLOTS("Home Slots", "RED_BED");

    public final String title;
    public final String icon;

    UpgradeType(String title, String icon) {
        this.title = title;
        this.icon = icon;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }
}
