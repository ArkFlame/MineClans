package com.arkflame.mineclans.enums;

import org.bukkit.ChatColor;

public enum RelationType {
    ENEMY(ChatColor.RED),
    NEUTRAL(ChatColor.YELLOW),
    TRUCE(ChatColor.GOLD),
    ALLY(ChatColor.AQUA),
    SAME_FACTION(ChatColor.GREEN);

    private final ChatColor color;

    RelationType(ChatColor color) {
        this.color = color;
    }

    public ChatColor getColor() {
        return color;
    }
}
