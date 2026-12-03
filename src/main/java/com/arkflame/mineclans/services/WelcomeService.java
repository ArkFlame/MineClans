package com.arkflame.mineclans.services;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.utils.ColorUtil;
import com.arkflame.mineclans.utils.OrderedLanes;

/**
 * Per-clan welcome title, shown to a player who joins the clan. Stored as two clan feature
 * values (title and subtitle) so no table is needed. Reads come from memory; writes run on
 * the database executor, one lane per clan.
 */
public final class WelcomeService {
    public static final String FEATURE = "welcome";
    private static final String TITLE_KEY = "title";
    private static final String SUBTITLE_KEY = "subtitle";
    private static final int DEFAULT_MAX_LENGTH = 32;

    /** A parsed welcome: a non-empty title and a possibly empty subtitle. */
    public static final class Text {
        public final String title;
        public final String subtitle;

        public Text(String title, String subtitle) {
            this.title = title;
            this.subtitle = subtitle;
        }
    }

    /** Result of a welcome change, reported back to the player. */
    public enum Outcome { SAVED, CLEARED, DISABLED, EMPTY, TOO_LONG, ERROR }

    private final MineClans plugin;
    private final Map<UUID, String> titles = new ConcurrentHashMap<>();
    private final Map<UUID, String> subtitles = new ConcurrentHashMap<>();
    private final OrderedLanes<UUID> writes = new OrderedLanes<>();

    public WelcomeService(MineClans plugin) {
        this.plugin = plugin;
    }

    public boolean enabled() {
        return plugin.getConfigService() != null && plugin.getConfigService().isEnabled(FEATURE);
    }

    public int maxLength() {
        return Math.max(1, plugin.getConfigService() == null ? DEFAULT_MAX_LENGTH
                : plugin.getConfigService().getInt(FEATURE, "max-length", DEFAULT_MAX_LENGTH));
    }

    /** Fade in, stay and fade out, in ticks, used when the welcome title is shown. */
    public int[] titleTimes() {
        if (plugin.getConfigService() == null) {
            return new int[] {10, 40, 10};
        }
        return new int[] {
            plugin.getConfigService().getInt(FEATURE, "fade-in", 10),
            plugin.getConfigService().getInt(FEATURE, "stay", 40),
            plugin.getConfigService().getInt(FEATURE, "fade-out", 10)
        };
    }

    /** Loads every stored welcome once at start-up, off the server thread. */
    public void load() {
        plugin.getDatabaseExecutor().run(() -> plugin.getDatabaseProvider().getFactionDAO()
                .loadFeatureValues(FEATURE, (id, entry) -> {
                    if (entry.getValue() == null) {
                        return;
                    }
                    if (TITLE_KEY.equals(entry.getKey())) {
                        titles.put(id, entry.getValue());
                    } else if (SUBTITLE_KEY.equals(entry.getKey())) {
                        subtitles.put(id, entry.getValue());
                    }
                })).exceptionally(error -> {
                    plugin.getLogger().log(Level.SEVERE, "MineClans could not load clan welcome titles", error);
                    return null;
                });
    }

    /** The welcome of a clan, or null when it has none. Reads memory only. */
    public Text messageOf(UUID factionId) {
        String title = factionId == null ? null : titles.get(factionId);
        if (title == null) {
            return null;
        }
        return new Text(title, subtitles.getOrDefault(factionId, ""));
    }

    /**
     * Validates and saves a welcome given as "title | subtitle". Colour codes are kept only when
     * {@code allowColor} is true (the sender has {@code mineclans.color}); otherwise they are stripped.
     */
    public CompletableFuture<Outcome> set(Faction faction, String raw, boolean allowColor) {
        if (!enabled()) {
            return CompletableFuture.completedFuture(Outcome.DISABLED);
        }
        Text text = parse(raw, allowColor);
        if (text == null) {
            return CompletableFuture.completedFuture(Outcome.EMPTY);
        }
        if (!fits(text, maxLength())) {
            return CompletableFuture.completedFuture(Outcome.TOO_LONG);
        }
        final UUID id = faction.getId();
        return writes.submit(id, () -> plugin.getDatabaseExecutor().supply(() -> {
            boolean live = plugin.getDisbandTombstones().writeIfLive(id, () -> {
                plugin.getDatabaseProvider().getFactionDAO().setFeature(id, FEATURE, TITLE_KEY, text.title);
                plugin.getDatabaseProvider().getFactionDAO().setFeature(id, FEATURE, SUBTITLE_KEY, text.subtitle);
            });
            if (!live) {
                throw new IllegalStateException("clan no longer exists; welcome not saved");
            }
            return Outcome.SAVED;
        })).handle((outcome, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "MineClans could not save a clan welcome", error);
                return Outcome.ERROR;
            }
            titles.put(id, text.title);
            subtitles.put(id, text.subtitle);
            return outcome;
        });
    }

    /** Removes the clan's welcome. */
    public CompletableFuture<Outcome> clear(Faction faction) {
        if (!enabled()) {
            return CompletableFuture.completedFuture(Outcome.DISABLED);
        }
        final UUID id = faction.getId();
        final String previousTitle = titles.remove(id);
        final String previousSubtitle = subtitles.remove(id);
        return writes.submit(id, () -> plugin.getDatabaseExecutor().supply(() -> {
            plugin.getDisbandTombstones().writeIfLive(id, () -> {
                plugin.getDatabaseProvider().getFactionDAO().setFeature(id, FEATURE, TITLE_KEY, null);
                plugin.getDatabaseProvider().getFactionDAO().setFeature(id, FEATURE, SUBTITLE_KEY, null);
            });
            return Outcome.CLEARED;
        })).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "MineClans could not clear a clan welcome", error);
            restore(id, previousTitle, previousSubtitle);
            return Outcome.ERROR;
        });
    }

    /** Forgets a disbanded clan's welcome. */
    public void forget(UUID factionId) {
        titles.remove(factionId);
        subtitles.remove(factionId);
    }

    private void restore(UUID id, String title, String subtitle) {
        if (title != null) {
            titles.put(id, title);
        }
        if (subtitle != null) {
            subtitles.put(id, subtitle);
        }
    }

    /**
     * Splits "title | subtitle" at the first bar. Both parts are trimmed; the subtitle may be
     * empty. Returns null when the title is empty. Pure.
     */
    static Text parse(String raw) {
        return parse(raw, false);
    }

    /**
     * Splits and cleans a welcome. Section signs and control characters are always removed; colour codes
     * survive only with {@code allowColor}. A title with no visible text is rejected.
     */
    static Text parse(String raw, boolean allowColor) {
        if (raw == null) {
            return null;
        }
        int bar = raw.indexOf('|');
        String title = ColorUtil.storable(bar < 0 ? raw : raw.substring(0, bar), allowColor);
        String subtitle = bar < 0 ? "" : ColorUtil.storable(raw.substring(bar + 1), allowColor);
        if (ColorUtil.visibleLength(title) == 0) {
            return null;
        }
        return new Text(title, subtitle);
    }

    /**
     * Both parts must fit {@code maxLength} visible characters (colour codes are free) and the stored raw
     * text must stay under {@link ColorUtil#MAX_RAW_LENGTH}. Pure.
     */
    static boolean fits(Text text, int maxLength) {
        return ColorUtil.visibleLength(text.title) <= maxLength
                && ColorUtil.visibleLength(text.subtitle) <= maxLength
                && text.title.length() <= ColorUtil.MAX_RAW_LENGTH
                && text.subtitle.length() <= ColorUtil.MAX_RAW_LENGTH;
    }
}
