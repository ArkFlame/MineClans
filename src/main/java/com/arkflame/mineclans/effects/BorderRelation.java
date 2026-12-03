package com.arkflame.mineclans.effects;

/** Relation buckets used to pick a border colour and a fallback particle. */
public enum BorderRelation {
    OWN("own"),
    ALLY("ally"),
    ENEMY("enemy"),
    NEUTRAL("neutral"),
    WILDERNESS("wilderness");

    private final String key;

    BorderRelation(String key) {
        this.key = key;
    }

    public String key() {
        return key;
    }
}
