package com.arkflame.mineclans.chat;

import java.util.Locale;

import com.arkflame.mineclans.api.results.ToggleChatResult.ToggleChatState;

/** Where a chat line goes: the global chat or one of the clan relation channels. */
public enum ChatChannel {
    PUBLIC,
    FACTION,
    ALLIANCE,
    TRUCE;

    /** Parses the {@code /f chat} argument. Returns null when the text names no channel. */
    public static ChatChannel parse(String raw) {
        if (raw == null) {
            return null;
        }
        switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "f":
            case "faction":
                return FACTION;
            case "a":
            case "alliance":
                return ALLIANCE;
            case "t":
            case "truce":
                return TRUCE;
            case "public":
            case "global":
                return PUBLIC;
            default:
                return null;
        }
    }

    /** Maps the player's stored chat mode to the channel a message should use. */
    public static ChatChannel fromState(ToggleChatState state) {
        if (state == null) {
            return PUBLIC;
        }
        switch (state) {
            case FACTION:
                return FACTION;
            case ALLIANCE:
                return ALLIANCE;
            case TRUCE:
                return TRUCE;
            default:
                return PUBLIC;
        }
    }

    /**
     * Routes one line. Clan channels only apply while chat is enabled in
     * chat.yml; otherwise every line stays in the public chat.
     */
    public static ChatChannel route(boolean chatEnabled, ToggleChatState state) {
        return chatEnabled ? fromState(state) : PUBLIC;
    }

    /** The stored chat mode that selects this channel. */
    public ToggleChatState toState() {
        switch (this) {
            case FACTION:
                return ToggleChatState.FACTION;
            case ALLIANCE:
                return ToggleChatState.ALLIANCE;
            case TRUCE:
                return ToggleChatState.TRUCE;
            default:
                return ToggleChatState.DISABLED;
        }
    }

    /** Key used for this channel in chat.yml and messages (lower case). */
    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean isClanChannel() {
        return this != PUBLIC;
    }
}
