package com.arkflame.mineclans.chat;

import java.util.EnumMap;
import java.util.Map;

import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.services.ConfigService;

/**
 * Immutable snapshot of chat.yml. Templates are colored once here, so the
 * per-message path only does placeholder substitution. Defaults match the
 * bundled chat.yml.
 */
public final class ChatSettings {
    static final String DEFAULT_GLOBAL_CLAN_TAG = "%mineclans_prefix%";
    static final String DEFAULT_GLOBAL_FALLBACK_TAG = "&e[{clan}] &r{role}";

    private final Map<Rank, String> roles;
    private final Map<ChatChannel, String> prefixes;
    private final Map<ChatChannel, String> formats;
    private final boolean globalEnabled;
    private final String globalClanTag;
    private final String globalFallbackTag;

    private ChatSettings(Map<Rank, String> roles, Map<ChatChannel, String> prefixes,
            Map<ChatChannel, String> formats, boolean globalEnabled, String globalClanTag,
            String globalFallbackTag) {
        this.roles = roles;
        this.prefixes = prefixes;
        this.formats = formats;
        this.globalEnabled = globalEnabled;
        this.globalClanTag = globalClanTag;
        this.globalFallbackTag = globalFallbackTag;
    }

    public static ChatSettings defaults() {
        return load(null);
    }

    /** Reads chat.yml. A null service, or a missing key, falls back to the default. */
    public static ChatSettings load(ConfigService configs) {
        Map<Rank, String> roles = new EnumMap<>(Rank.class);
        for (Rank rank : Rank.values()) {
            String symbol = text(configs, "roles." + rank.name(), rank.getStars());
            roles.put(rank, ChatColors.color(symbol));
        }

        Map<ChatChannel, String> prefixes = new EnumMap<>(ChatChannel.class);
        Map<ChatChannel, String> formats = new EnumMap<>(ChatChannel.class);
        for (ChatChannel channel : ChatChannel.values()) {
            if (!channel.isClanChannel()) {
                continue;
            }
            String base = "channels." + channel.key() + ".";
            prefixes.put(channel, ChatColors.color(text(configs, base + "prefix", defaultPrefix(channel))));
            formats.put(channel, ChatColors.color(text(configs, base + "format", defaultFormat(channel))));
        }

        boolean globalEnabled = configs == null || configs.getBoolean("chat", "global.enabled", true);
        String clanTag = text(configs, "global.clan-tag", DEFAULT_GLOBAL_CLAN_TAG);
        String fallback = ChatColors.color(text(configs, "global.fallback-clan-tag", DEFAULT_GLOBAL_FALLBACK_TAG));
        return new ChatSettings(roles, prefixes, formats, globalEnabled, clanTag, fallback);
    }

    private static String text(ConfigService configs, String path, String fallback) {
        if (configs == null) {
            return fallback;
        }
        Object value = configs.get("chat", path);
        return value == null ? fallback : String.valueOf(value);
    }

    private static String defaultPrefix(ChatChannel channel) {
        switch (channel) {
            case ALLIANCE:
                return "&d[Alliance] ";
            case TRUCE:
                return "&6[Truce] ";
            default:
                return "&e[Clan] ";
        }
    }

    private static String defaultFormat(ChatChannel channel) {
        switch (channel) {
            case ALLIANCE:
            case TRUCE:
                return "{prefix}[{clan}] {role}{player}&7: &f{message}";
            default:
                return "{prefix}{role}{player}&7: &f{message}";
        }
    }

    /** Role symbol for a rank, already colored. Empty when the rank has none. */
    public String roleSymbol(Rank rank) {
        String symbol = rank == null ? null : roles.get(rank);
        return symbol == null ? "" : symbol;
    }

    public String prefix(ChatChannel channel) {
        String prefix = prefixes.get(channel);
        return prefix == null ? "" : prefix;
    }

    /** Colored template for a clan channel, or an empty string for public chat. */
    public String format(ChatChannel channel) {
        String format = formats.get(channel);
        return format == null ? "" : format;
    }

    public boolean globalEnabled() {
        return globalEnabled;
    }

    /** Clan tag template for global chat. May hold PlaceholderAPI placeholders. */
    public String globalClanTag() {
        return globalClanTag;
    }

    /** Clan tag used when PlaceholderAPI is missing or does not resolve the tag. */
    public String globalFallbackTag() {
        return globalFallbackTag;
    }
}
