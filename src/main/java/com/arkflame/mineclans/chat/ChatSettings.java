package com.arkflame.mineclans.chat;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

import org.bukkit.configuration.ConfigurationSection;

import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.services.ConfigService;

/**
 * Immutable snapshot of chat.yml. Templates are colored once here, so the
 * per-message path only does placeholder substitution. Defaults match the
 * bundled chat.yml.
 *
 * <p>A channel prefix or format is either a plain string (used for every
 * language) or a map of language code to string. Lookups for a player try the
 * player's language, then the default language. A channel with no prefix in
 * chat.yml reports none for a player, so the caller can use messages.yml.
 */
public final class ChatSettings {
    static final String DEFAULT_GLOBAL_CLAN_TAG = "%mineclans_prefix%";
    static final String DEFAULT_GLOBAL_FALLBACK_TAG = "&e[{clan}] &r{role}";
    /** Key used for a plain string value, which applies to every language. */
    static final String ANY_LANGUAGE = "*";
    /** Default language when none is given. */
    static final String BASE_LANGUAGE = "en";

    private final Map<Rank, String> roles;
    private final Map<ChatChannel, Texts> prefixes;
    private final Map<ChatChannel, Texts> formats;
    private final String defaultLanguage;
    private final boolean globalEnabled;
    private final String globalClanTag;
    private final String globalFallbackTag;

    private ChatSettings(Map<Rank, String> roles, Map<ChatChannel, Texts> prefixes,
            Map<ChatChannel, Texts> formats, String defaultLanguage, boolean globalEnabled,
            String globalClanTag, String globalFallbackTag) {
        this.roles = roles;
        this.prefixes = prefixes;
        this.formats = formats;
        this.defaultLanguage = defaultLanguage;
        this.globalEnabled = globalEnabled;
        this.globalClanTag = globalClanTag;
        this.globalFallbackTag = globalFallbackTag;
    }

    public static ChatSettings defaults() {
        return load(null);
    }

    /** Reads chat.yml with the default language {@value #BASE_LANGUAGE}. */
    public static ChatSettings load(ConfigService configs) {
        return load(configs, BASE_LANGUAGE);
    }

    /**
     * Reads chat.yml. A null service, or a missing key, falls back to the built-in default.
     *
     * @param defaultLanguage language code used when a player's language has no entry (language.yml default)
     */
    public static ChatSettings load(ConfigService configs, String defaultLanguage) {
        return parse(path -> lookup(configs, path), defaultLanguage);
    }

    private static Object lookup(ConfigService configs, String path) {
        if (configs == null) {
            return null;
        }
        Object value = configs.get("chat", path);
        if (value instanceof ConfigurationSection) {
            return ((ConfigurationSection) value).getValues(false);
        }
        return value;
    }

    /** Builds settings from any key lookup. Package-private so tests can feed plain maps. */
    static ChatSettings parse(Function<String, Object> chat, String defaultLanguage) {
        String language = normalizeLanguage(defaultLanguage);
        if (language == null) {
            language = BASE_LANGUAGE;
        }

        Map<Rank, String> roles = new EnumMap<>(Rank.class);
        for (Rank rank : Rank.values()) {
            roles.put(rank, ChatColors.color(text(chat, "roles." + rank.name(), rank.getStars())));
        }

        Map<ChatChannel, Texts> prefixes = new EnumMap<>(ChatChannel.class);
        Map<ChatChannel, Texts> formats = new EnumMap<>(ChatChannel.class);
        for (ChatChannel channel : ChatChannel.values()) {
            if (!channel.isClanChannel()) {
                continue;
            }
            String base = "channels." + channel.key() + ".";
            Texts prefix = Texts.read(chat.apply(base + "prefix"));
            if (prefix != null) {
                prefixes.put(channel, prefix);
            }
            Texts format = Texts.read(chat.apply(base + "format"));
            if (format != null) {
                formats.put(channel, format);
            }
        }

        boolean globalEnabled = bool(chat, "global.enabled", true);
        String clanTag = text(chat, "global.clan-tag", DEFAULT_GLOBAL_CLAN_TAG);
        String fallback = ChatColors.color(text(chat, "global.fallback-clan-tag", DEFAULT_GLOBAL_FALLBACK_TAG));
        return new ChatSettings(roles, prefixes, formats, language, globalEnabled, clanTag, fallback);
    }

    private static String text(Function<String, Object> chat, String path, String fallback) {
        Object value = chat.apply(path);
        return value == null ? fallback : String.valueOf(value);
    }

    private static boolean bool(Function<String, Object> chat, String path, boolean fallback) {
        Object value = chat.apply(path);
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        if (value instanceof String) {
            return Boolean.parseBoolean(((String) value).trim());
        }
        return fallback;
    }

    /** Lower-case trimmed language code, or null when blank. */
    static String normalizeLanguage(String code) {
        if (code == null) {
            return null;
        }
        String trimmed = code.trim().toLowerCase(java.util.Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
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

    /** Colored prefix of a clan channel in the default language. Empty for public chat. */
    public String prefix(ChatChannel channel) {
        return prefix(channel, null);
    }

    /**
     * Colored prefix of a clan channel for a language: the language, then the default language, then the
     * first value configured. Empty for public chat.
     */
    public String prefix(ChatChannel channel, String language) {
        if (!channel.isClanChannel()) {
            return "";
        }
        Texts texts = prefixes.get(channel);
        if (texts == null) {
            return ChatColors.color(defaultPrefix(channel));
        }
        return texts.pick(normalizeLanguage(language), defaultLanguage);
    }

    /**
     * True when chat.yml sets a prefix or a format for the clan channel. When false, the caller should use the
     * messages.yml text instead.
     */
    public boolean configured(ChatChannel channel) {
        return channel.isClanChannel() && (prefixes.containsKey(channel) || formats.containsKey(channel));
    }

    /**
     * chat.yml format for a player's language, used for localized (per-language) clan chat. Null when chat.yml
     * does not configure the channel, so the caller can fall back to messages.yml.
     */
    public String localizedFormat(ChatChannel channel, String language) {
        return configured(channel) ? format(channel, language) : null;
    }

    /** Colored template for a clan channel in the default language, or an empty string for public chat. */
    public String format(ChatChannel channel) {
        return format(channel, null);
    }

    /** Colored template for a clan channel for a language, or an empty string for public chat. */
    public String format(ChatChannel channel, String language) {
        if (!channel.isClanChannel()) {
            return "";
        }
        Texts texts = formats.get(channel);
        if (texts == null) {
            return ChatColors.color(defaultFormat(channel));
        }
        return texts.pick(normalizeLanguage(language), defaultLanguage);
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

    /**
     * Colored text of one channel setting: a plain value under {@link #ANY_LANGUAGE}, or one value per
     * language code. Immutable.
     */
    static final class Texts {
        private final Map<String, String> byLanguage;

        private Texts(Map<String, String> byLanguage) {
            this.byLanguage = byLanguage;
        }

        /** Reads a YAML value: a string, or a map of language code to string. Null when nothing usable is set. */
        static Texts read(Object value) {
            Map<String, String> out = new LinkedHashMap<>();
            if (value instanceof Map) {
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                    String code = entry.getKey() == null ? null : normalizeLanguage(String.valueOf(entry.getKey()));
                    if (code != null && entry.getValue() != null) {
                        out.put(code, ChatColors.color(String.valueOf(entry.getValue())));
                    }
                }
            } else if (value != null) {
                out.put(ANY_LANGUAGE, ChatColors.color(String.valueOf(value)));
            }
            return out.isEmpty() ? null : new Texts(out);
        }

        /** Text for the language, then for the default language. Null when neither is configured. */
        String select(String language, String defaultLanguage) {
            String plain = byLanguage.get(ANY_LANGUAGE);
            if (plain != null) {
                return plain;
            }
            String text = language == null ? null : byLanguage.get(language);
            if (text == null && defaultLanguage != null) {
                text = byLanguage.get(defaultLanguage);
            }
            return text;
        }

        /** Like {@link #select}, but never null: the first configured value is the last resort. */
        String pick(String language, String defaultLanguage) {
            String text = select(language, defaultLanguage);
            return text != null ? text : byLanguage.values().iterator().next();
        }
    }
}
