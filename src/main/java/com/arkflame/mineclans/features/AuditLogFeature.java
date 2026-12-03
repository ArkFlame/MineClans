package com.arkflame.mineclans.features;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.daos.sql.FactionDAO;
import com.arkflame.mineclans.services.DisbandTombstones;
import com.arkflame.mineclans.utils.Paginator;

/**
 * Clan audit log: a short history of joins, leaves, kicks, promotions, claims and other
 * clan actions, shown to moderators with {@code /f audit [page]}. Entries live in the faction
 * feature table, so they follow the clan across restarts.
 *
 * <p>Callers record an entry only after the action has succeeded, so the log never shows an
 * action that was refused or rolled back. Completed disbands cannot stay in the clan's own
 * rows because the clan is deleted; they go to a separate disband ledger that survives the
 * deletion and is shown with {@code /f audit disbanded [page]}. Writes run on the database
 * executor and never block the caller.
 */
public final class AuditLogFeature extends FeatureCommand {
    public static final String PERMISSION = "mineclans.audit";
    /** Admin permission for the disband ledger, {@code /f audit disbanded [page]}. */
    public static final String ADMIN_PERMISSION = "mineclans.admin.audit";
    static final String AUDIT = "audit";
    static final String DISBANDED = "disbanded";
    /** Feature name of the disband ledger rows; never loaded per clan. */
    static final String DISBAND_FEATURE = "disband-log";
    /**
     * Owner id of the disband ledger rows. No clan has this id, so the rows are never
     * deleted with a clan and survive every disband.
     */
    static final UUID DISBAND_LEDGER = new UUID(0L, 0L);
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
        boolean ledger = args.length > 0 && DISBANDED.equalsIgnoreCase(args[0].trim());
        String[] pageArgs = ledger ? Arrays.copyOfRange(args, 1, args.length) : args;
        if (!player.hasPermission(ledger ? ADMIN_PERMISSION : PERMISSION)) {
            feature.send(player, "no-permission");
            return;
        }
        int page = 1;
        if (pageArgs.length > 0) {
            try {
                page = Integer.parseInt(pageArgs[0].trim());
            } catch (NumberFormatException error) {
                feature.send(player, ledger ? "audit.disbanded-usage" : "audit.usage");
                return;
            }
        }
        if (ledger) {
            feature.showDisbanded(player, Math.max(1, page));
        } else {
            feature.show(player, Math.max(1, page));
        }
    }

    private void show(Player player, int page) {
        Faction own = faction(player, true);
        if (own == null) {
            return;
        }
        int pageSize = pageSize();
        UUID factionId = own.getId();
        query(player, () -> dao().getFeatures(factionId, AUDIT),
                entries -> reply(player, entries, page, pageSize, "audit.empty", "audit.header"));
    }

    /** Lists disbanded clans, newest first. Needs no clan membership, only {@link #ADMIN_PERMISSION}. */
    private void showDisbanded(Player player, int page) {
        int pageSize = pageSize();
        query(player, () -> dao().getFeatures(DISBAND_LEDGER, DISBAND_FEATURE),
                entries -> reply(player, entries, page, pageSize, "audit.disbanded-empty", "audit.disbanded-header"));
    }

    private void reply(Player player, Map<String, String> entries, int requestedPage, int pageSize,
            String emptyKey, String headerKey) {
        List<String> newestFirst = sortedNewestFirst(entries.keySet());
        if (newestFirst.isEmpty()) {
            send(player, emptyKey);
            return;
        }
        int pages = pageCount(newestFirst.size(), pageSize);
        int page = Math.min(requestedPage, pages);
        send(player, headerKey, "%page%", String.valueOf(page), "%pages%", String.valueOf(pages));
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
            // A clan being disbanded must not get new audit rows after its mark; its delete removes the rest.
            DisbandTombstones.WriteTicket ticket = plugin.getDisbandTombstones().begin(factionId);
            if (ticket == null) {
                return;
            }
            try {
                FactionDAO dao = plugin.getDatabaseProvider().getFactionDAO();
                dao.setFeature(factionId, AUDIT, key, value);
                for (String stale : keysToPrune(dao.getFeatures(factionId, AUDIT).keySet(), max)) {
                    dao.setFeature(factionId, AUDIT, stale, null);
                }
            } finally {
                ticket.close();
            }
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "MineClans could not write the clan audit log", error);
            return null;
        });
    }

    /**
     * Records a player-initiated bank withdrawal at or above {@code bank-withdraw-threshold}.
     * Call only after the money has moved. Clan upgrade charges come from the bank too, but
     * they are logged as the upgrade itself, so they must not reach this method.
     */
    public static void recordBankWithdraw(Faction faction, String actor, double amount) {
        if (amount < bankWithdrawThreshold()) {
            return;
        }
        record(faction, actor, "bank-withdraw", String.format(Locale.ROOT, "%.2f", amount));
    }

    /**
     * Records a completed disband in the disband ledger, keeping the clan name in the entry
     * because the clan's own rows are deleted with it. Call only after the delete has committed.
     */
    public static void recordDisband(String factionName, String actor) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || factionName == null || !FeatureCommand.enabled(plugin.getConfigService(), FEATURE)
                || !eventEnabled(plugin, "disband")) {
            return;
        }
        String key = key(System.currentTimeMillis(), SEQUENCE.incrementAndGet());
        String value = value("disband", actor, factionName);
        int max = maxEntries(plugin);
        plugin.getDatabaseExecutor().run(() -> {
            FactionDAO dao = plugin.getDatabaseProvider().getFactionDAO();
            dao.setFeature(DISBAND_LEDGER, DISBAND_FEATURE, key, value);
            for (String stale : keysToPrune(dao.getFeatures(DISBAND_LEDGER, DISBAND_FEATURE).keySet(), max)) {
                dao.setFeature(DISBAND_LEDGER, DISBAND_FEATURE, stale, null);
            }
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "MineClans could not write the disband ledger", error);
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
        // Page 0 and below have always shown the first page; keep that.
        return new ArrayList<>(new Paginator<>(newestFirst, pageSize).getPage(Math.max(1, page)));
    }

    private static String formatTime(String key) {
        return TIME.format(Instant.ofEpochMilli(millisOf(key)).atZone(ZoneId.systemDefault()));
    }
}
