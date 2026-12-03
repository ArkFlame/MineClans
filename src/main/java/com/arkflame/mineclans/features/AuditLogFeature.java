package com.arkflame.mineclans.features;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.daos.sql.FactionDAO;

/**
 * Clan audit log: a short history of joins, leaves, kicks, promotions and demotions,
 * shown to moderators with {@code /f audit [page]}. Entries live in the faction
 * feature table, so they follow the clan across restarts. Writes run on the database
 * executor and never block the caller.
 */
public final class AuditLogFeature extends FeatureCommand {
    public static final String PERMISSION = "mineclans.audit";
    static final String AUDIT = "audit";
    private static final String FEATURE = "audit";
    private static final int DEFAULT_MAX_ENTRIES = 200;
    private static final int DEFAULT_PAGE_SIZE = 8;
    private static final double DEFAULT_BANK_WITHDRAW_THRESHOLD = 1000.0;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm");
    private static final AtomicLong SEQUENCE = new AtomicLong();

    public AuditLogFeature(MineClans plugin) {
        super(plugin, FEATURE, FEATURE);
    }

    public static AuditLogFeature get() {
        return new AuditLogFeature(MineClans.getInstance());
    }

    @Override
    public void execute(Player player, String[] args) {
        handle(player, args);
    }

    public static void handle(Player player, String[] args) {
        AuditLogFeature feature = get();
        if (!feature.enabled()) {
            feature.disabled(player);
            return;
        }
        if (!player.hasPermission(PERMISSION)) {
            feature.send(player, "no-permission");
            return;
        }
        int page = 1;
        if (args.length > 0) {
            try {
                page = Integer.parseInt(args[0].trim());
            } catch (NumberFormatException error) {
                feature.send(player, "audit.usage");
                return;
            }
        }
        feature.show(player, Math.max(1, page));
    }

    private void show(Player player, int page) {
        Faction own = faction(player, true);
        if (own == null) {
            return;
        }
        int pageSize = pageSize();
        UUID factionId = own.getId();
        query(player, () -> dao().getFeatures(factionId, AUDIT), entries -> reply(player, entries, page, pageSize));
    }

    private void reply(Player player, Map<String, String> entries, int requestedPage, int pageSize) {
        List<String> newestFirst = sortedNewestFirst(entries.keySet());
        if (newestFirst.isEmpty()) {
            send(player, "audit.empty");
            return;
        }
        int pages = pageCount(newestFirst.size(), pageSize);
        int page = Math.min(requestedPage, pages);
        send(player, "audit.header", "%page%", String.valueOf(page), "%pages%", String.valueOf(pages));
        for (String key : pageKeys(newestFirst, page, pageSize)) {
            String[] parts = parse(entries.get(key));
            send(player, "audit.line", "%time%", formatTime(key), "%actor%", parts[1],
                    "%action%", parts[0], "%detail%", parts[2]);
        }
    }

    /**
     * Writes one entry for a clan and trims the oldest entries beyond {@code max-entries}.
     * Safe to call from any thread; does nothing when the feature is disabled.
     */
    public static void record(Faction faction, String actor, String action, String detail) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || faction == null || !FeatureCommand.enabled(plugin.getConfigService(), FEATURE)
                || !eventEnabled(plugin, action)) {
            return;
        }
        UUID factionId = faction.getId();
        String key = key(System.currentTimeMillis(), SEQUENCE.incrementAndGet());
        String value = value(action, actor, detail);
        int max = maxEntries(plugin);
        plugin.getDatabaseExecutor().run(() -> {
            FactionDAO dao = plugin.getDatabaseProvider().getFactionDAO();
            dao.setFeature(factionId, AUDIT, key, value);
            for (String stale : keysToPrune(dao.getFeatures(factionId, AUDIT).keySet(), max)) {
                dao.setFeature(factionId, AUDIT, stale, null);
            }
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "MineClans could not write the clan audit log", error);
            return null;
        });
    }

    /** Per-event toggle under {@code events:} in audit.yml. Unknown or missing toggles default to on. */
    static boolean eventEnabled(MineClans plugin, String action) {
        return plugin.getConfigService().getBoolean(FEATURE, "events." + action, true);
    }

    /** Smallest bank withdrawal worth recording; {@code bank-withdraw-threshold} in audit.yml. */
    public static double bankWithdrawThreshold() {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null) {
            return DEFAULT_BANK_WITHDRAW_THRESHOLD;
        }
        return plugin.getConfigService().getDouble(FEATURE, "bank-withdraw-threshold", DEFAULT_BANK_WITHDRAW_THRESHOLD);
    }

    private static int maxEntries(MineClans plugin) {
        Object configured = plugin.getConfigService().get(FEATURE, "max-entries");
        return configured instanceof Number ? Math.max(1, ((Number) configured).intValue()) : DEFAULT_MAX_ENTRIES;
    }

    private int pageSize() {
        Object configured = plugin.getConfigService().get(FEATURE, "page-size");
        return configured instanceof Number ? Math.max(1, ((Number) configured).intValue()) : DEFAULT_PAGE_SIZE;
    }

    /** Sortable key: zero-padded time, then a sequence number so entries in one millisecond stay unique. */
    static String key(long millis, long sequence) {
        return String.format("%015d-%06d", millis, sequence % 1_000_000L);
    }

    static long millisOf(String key) {
        int dash = key.indexOf('-');
        try {
            return Long.parseLong(dash < 0 ? key : key.substring(0, dash));
        } catch (NumberFormatException error) {
            return 0L;
        }
    }

    /** Stores {@code action|actor|detail}; the separator is removed from the parts so parsing stays exact. */
    static String value(String action, String actor, String detail) {
        return clean(action) + "|" + clean(actor) + "|" + clean(detail);
    }

    static String[] parse(String value) {
        if (value == null) {
            return new String[] {"?", "?", ""};
        }
        String[] parts = value.split("\\|", 3);
        String[] parsed = {"?", "?", ""};
        for (int i = 0; i < parts.length && i < 3; i++) {
            parsed[i] = parts[i];
        }
        return parsed;
    }

    private static String clean(String text) {
        return text == null ? "" : text.replace('|', '/').replace('\n', ' ').trim();
    }

    static List<String> sortedNewestFirst(Collection<String> keys) {
        List<String> sorted = new ArrayList<>(keys);
        Collections.sort(sorted, Collections.reverseOrder());
        return sorted;
    }

    /** Keys that fall outside the newest {@code max}; the input may be in any order. */
    static List<String> keysToPrune(Collection<String> keys, int max) {
        List<String> oldestFirst = new ArrayList<>(keys);
        Collections.sort(oldestFirst);
        int excess = oldestFirst.size() - Math.max(1, max);
        return excess <= 0 ? Collections.<String>emptyList() : new ArrayList<>(oldestFirst.subList(0, excess));
    }

    static int pageCount(int entries, int pageSize) {
        return Math.max(1, (entries + pageSize - 1) / pageSize);
    }

    static List<String> pageKeys(List<String> newestFirst, int page, int pageSize) {
        int from = Math.max(0, (page - 1) * pageSize);
        int to = Math.min(newestFirst.size(), from + pageSize);
        return from >= to ? Collections.<String>emptyList() : newestFirst.subList(from, to);
    }

    private static String formatTime(String key) {
        return TIME.format(Instant.ofEpochMilli(millisOf(key)).atZone(ZoneId.systemDefault()));
    }
}
