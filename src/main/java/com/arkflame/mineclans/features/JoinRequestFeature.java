package com.arkflame.mineclans.features;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.features.JoinRequestRules.Decision;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.services.RoleGate;

/**
 * Join requests to a closed clan: /f request &lt;clan&gt; asks to join, /f requests lists the pending asks,
 * /f accept &lt;player&gt; approves one (it becomes an invite, so the player then runs /f join) and /f deny &lt;player&gt;
 * drops it. Requests are stored as feature rows of the clan (feature "requests", key = player UUID, value =
 * {@code <created millis>|<name>}), so no schema change is needed. A denial is kept as a row in feature
 * "request-denied" until its cooldown passes. Expired requests are dropped when the clan's list is read, with no timer.
 *
 * <p>Every database call runs on the database executor. Tab completion reads only {@link #PENDING_NAMES}, the names the
 * last database read or write saw, so a tab press never queries the database.
 */
public final class JoinRequestFeature extends FeatureCommand {
    static final String REQUESTS = "requests";
    static final String DENIED = "request-denied";
    private static final String PERMISSION = "mineclans.requests";
    private static final int DEFAULT_MAX_PENDING = 20;
    private static final long HOUR_MILLIS = 3_600_000L;
    private static final long SECOND_MILLIS = 1_000L;

    /** Pending requester names per clan, for tab completion only. Written by database work, read without the database. */
    private static final Map<UUID, Set<String>> PENDING_NAMES = new ConcurrentHashMap<>();
    /** Last alert time per clan, epoch millis. Checked and set in one compute call so two requests cannot both alert. */
    private static final Map<UUID, Long> LAST_ALERT = new ConcurrentHashMap<>();

    public JoinRequestFeature(MineClans plugin) {
        super(plugin, "requests", REQUESTS);
    }

    /** Dispatch from /f request, /f requests, /f accept and /f deny. The feature switch and permission run first. */
    public static void handle(Player player, String action, String[] args) {
        JoinRequestFeature feature = new JoinRequestFeature(MineClans.getInstance());
        if (feature.refuseIfDisabled(player)) {
            return;
        }
        if (!player.hasPermission(PERMISSION)) {
            feature.send(player, "no-permission");
            return;
        }
        switch (action.toLowerCase(Locale.ROOT)) {
            case "request":
                feature.request(player, args);
                break;
            case "requests":
                feature.list(player);
                break;
            case "accept":
                feature.review(player, args, true);
                break;
            case "deny":
                feature.review(player, args, false);
                break;
            default:
                feature.send(player, "requests.usage");
                break;
        }
    }

    @Override
    public void execute(Player player, String[] args) {
        handle(player, name, args);
    }

    /** Tab completion for the feature name itself is not offered; accept and deny complete through {@link #completePending}. */
    @Override
    public List<String> complete(Player player, String[] args) {
        return Collections.emptyList();
    }

    /**
     * Requester names for /f accept and /f deny, from the in-memory cache of the sender's clan. Never reads the database,
     * so it may be empty until the clan's requests were listed or changed on this server.
     */
    public static List<String> completePending(Player player, String typed) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || plugin.getFactionPlayerManager() == null) {
            return Collections.emptyList();
        }
        FactionPlayer member = plugin.getFactionPlayerManager().getIfCached(player.getUniqueId());
        Faction own = member == null ? null : member.getFaction();
        if (own == null) {
            return Collections.emptyList();
        }
        Set<String> names = PENDING_NAMES.get(own.getId());
        return names == null ? Collections.emptyList() : JoinRequestRules.namesStartingWith(names, typed);
    }

    private void request(Player player, String[] args) {
        if (args.length != 1) {
            send(player, "requests.request-usage");
            return;
        }
        FactionPlayer self = member(player);
        boolean inClan = self != null && self.getFaction() != null;
        Faction clan = plugin.getFactionManager().getFaction(args[0]);
        if (clan == null) {
            send(player, "requests.clan-missing", "%clan%", args[0]);
            return;
        }
        UUID playerId = player.getUniqueId();
        UUID clanId = clan.getId();
        boolean open = clan.isOpen();
        int cap = JoinRequestRules.clampCap(maxPending());
        String playerName = player.getName();
        guardedWrite(player, clanId, () -> {
            // Ban, pending and denial reads hit the database, so they run here on the database executor.
            long now = System.currentTimeMillis();
            boolean banned = ExtrasFeature.isBanned(clan, playerId);
            Map<String, String> pending = livePending(clanId, now);
            String key = playerId.toString();
            boolean deniedRecently = JoinRequestRules.deniedRecently(
                    parseMillis(dao().getFeatureValue(clanId, DENIED, key)), now, denyCooldownMillis());
            Decision decision = JoinRequestRules.decideRequest(inClan, open, banned, pending.containsKey(key),
                    pending.size(), cap, deniedRecently);
            if (decision == Decision.ALLOWED) {
                dao().setFeature(clanId, REQUESTS, key, JoinRequestRules.encode(now, playerName));
                PENDING_NAMES.computeIfAbsent(clanId, id -> ConcurrentHashMap.newKeySet()).add(playerName);
            }
            return decision;
        }, decision -> {
            replyRequest(player, clan.getName(), decision);
            if (decision == Decision.ALLOWED) {
                alertMembers(clan, playerName);
            }
        });
    }

    private void replyRequest(Player player, String clanName, Decision decision) {
        switch (decision) {
            case ALLOWED:
                send(player, "requests.requested", "%clan%", clanName);
                break;
            case ALREADY_IN_CLAN:
                send(player, "requests.already-in-clan");
                break;
            case CLAN_OPEN:
                send(player, "requests.clan-open", "%clan%", clanName);
                break;
            case BANNED:
                send(player, "requests.banned", "%clan%", clanName);
                break;
            case ALREADY_PENDING:
                send(player, "requests.already-pending", "%clan%", clanName);
                break;
            case DENIED_RECENTLY:
                send(player, "requests.denied-recently", "%clan%", clanName);
                break;
            default:
                send(player, "requests.full", "%clan%", clanName);
                break;
        }
    }

    /** Tells the reviewers online in the clan that a request arrived, at most once per alert cooldown. */
    private void alertMembers(Faction clan, String requesterName) {
        long now = System.currentTimeMillis();
        long cooldown = alertCooldownMillis();
        boolean[] due = { false };
        LAST_ALERT.compute(clan.getId(), (id, last) -> {
            if (JoinRequestRules.alertDue(last == null ? 0L : last, now, cooldown)) {
                due[0] = true;
                return now;
            }
            return last;
        });
        if (!due[0]) {
            return;
        }
        for (UUID memberId : clan.getOnlineMembers()) {
            Player member = Bukkit.getPlayer(memberId);
            if (member == null) {
                continue;
            }
            MineClans.runForEntity(member, () -> {
                if (!member.isOnline()) {
                    return;
                }
                FactionPlayer seat = plugin.getFactionPlayerManager().getIfCached(member.getUniqueId());
                Rank rank = seat == null ? null : seat.getRank();
                if (JoinRequestRules.alertsRecipient(rank, RoleGate.allowed(member, "invite"))) {
                    send(member, "requests.alert", "%player%", requesterName);
                }
            });
        }
    }

    private void list(Player player) {
        Faction own = faction(player, true);
        if (own == null) {
            return;
        }
        query(player, () -> {
            Map<String, String> pending = livePending(own.getId(), System.currentTimeMillis());
            rememberNames(own.getId(), pending);
            return pending;
        }, pending -> {
            if (pending.isEmpty()) {
                send(player, "requests.none");
                return;
            }
            send(player, "requests.header", "%count%", Integer.toString(pending.size()));
            for (String stored : pending.values()) {
                send(player, "requests.line", "%player%", JoinRequestRules.name(stored));
            }
        });
    }

    private void review(Player player, String[] args, boolean approve) {
        Faction own = faction(player, true);
        if (own == null) {
            return;
        }
        if (args.length != 1) {
            send(player, approve ? "requests.accept-usage" : "requests.deny-usage");
            return;
        }
        UUID clanId = own.getId();
        String clanName = own.getName();
        guardedWrite(player, clanId, () -> {
            long now = System.currentTimeMillis();
            Map<String, String> pending = livePending(clanId, now);
            String key = pendingKey(pending, args[0]);
            if (key == null) {
                return null;
            }
            String name = JoinRequestRules.name(pending.get(key));
            dao().setFeature(clanId, REQUESTS, key, null);
            forgetName(clanId, name);
            UUID requester = UUID.fromString(key);
            // A player who joined another clan after asking is no longer waiting: the stale request is dropped, not invited.
            boolean requesterHasClan = approve && hasClan(requester);
            if (JoinRequestRules.inviteOnAccept(approve, requesterHasClan)) {
                plugin.getDatabaseProvider().getInvitedDAO().addInvitedMember(clanId, requester);
            } else if (!approve) {
                dao().setFeature(clanId, DENIED, key, Long.toString(now));
            }
            return requesterHasClan ? null : new Reviewed(requester, name);
        }, reviewed -> {
            if (reviewed == null) {
                send(player, "requests.not-found", "%player%", args[0]);
                return;
            }
            send(player, approve ? "requests.accepted" : "requests.denied", "%player%", reviewed.name);
            notifyRequester(reviewed.playerId, clanName, approve);
        });
    }

    /** Database-executor check: true when the player already belongs to some clan. */
    private boolean hasClan(UUID playerId) {
        FactionPlayer requester = plugin.getFactionPlayerManager().getOrLoad(playerId);
        return requester != null && requester.getFaction() != null;
    }

    /** The requester, if online, hears the answer on their own region thread. Bukkit's player lookup is read-only. */
    private void notifyRequester(UUID requester, String clanName, boolean approved) {
        Player target = Bukkit.getPlayer(requester);
        if (target == null) {
            return;
        }
        MineClans.runForEntity(target, () -> {
            if (target.isOnline()) {
                send(target, approved ? "requests.accepted-self" : "requests.denied-self", "%clan%", clanName);
            }
        });
    }

    /**
     * The clan's pending requests with expired ones removed. Runs on the database executor: the expired rows are
     * deleted here, so the read is the only place a request is ever pruned.
     */
    private Map<String, String> livePending(UUID clanId, long now) {
        Map<String, String> pending = new LinkedHashMap<>(dao().getFeatures(clanId, REQUESTS));
        for (String key : JoinRequestRules.expiredKeys(pending, now, expireMillis())) {
            dao().setFeature(clanId, REQUESTS, key, null);
            pending.remove(key);
        }
        return pending;
    }

    static void rememberNames(UUID clanId, Map<String, String> pending) {
        Set<String> names = ConcurrentHashMap.newKeySet();
        for (String stored : pending.values()) {
            String name = JoinRequestRules.name(stored);
            if (name != null) {
                names.add(name);
            }
        }
        PENDING_NAMES.put(clanId, names);
    }

    /**
     * Drops the in-memory request names and alert cooldown of a disbanded clan. The request rows live in the clan's
     * feature rows and are removed by ClanDataPurge; this clears the copies kept for tab completion and alerts.
     */
    public static void forgetClan(UUID clanId) {
        if (clanId != null) {
            PENDING_NAMES.remove(clanId);
            LAST_ALERT.remove(clanId);
        }
    }

    /** True while the clan has any in-memory request name or alert record. For tests. */
    static boolean holdsClan(UUID clanId) {
        return PENDING_NAMES.containsKey(clanId) || LAST_ALERT.containsKey(clanId);
    }

    private static void forgetName(UUID clanId, String name) {
        Set<String> names = PENDING_NAMES.get(clanId);
        if (names != null && name != null) {
            names.remove(name);
        }
    }

    /** The stored player key whose name matches, ignoring case, or null when no request has that name. */
    static String pendingKey(Map<String, String> pending, String name) {
        for (Map.Entry<String, String> entry : pending.entrySet()) {
            String stored = JoinRequestRules.name(entry.getValue());
            if (stored != null && stored.equalsIgnoreCase(name)) {
                return entry.getKey();
            }
        }
        return null;
    }

    private static long parseMillis(String stored) {
        try {
            return stored == null ? 0L : Long.parseLong(stored);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private int maxPending() {
        Object configured = plugin.getConfigService().get(REQUESTS, "max-pending");
        return configured instanceof Number ? ((Number) configured).intValue() : DEFAULT_MAX_PENDING;
    }

    private long expireMillis() {
        return (long) (plugin.getConfigService().getDouble(REQUESTS, "expire-hours", 72) * HOUR_MILLIS);
    }

    private long denyCooldownMillis() {
        return (long) (plugin.getConfigService().getDouble(REQUESTS, "deny-cooldown-hours", 24) * HOUR_MILLIS);
    }

    private long alertCooldownMillis() {
        return (long) (plugin.getConfigService().getDouble(REQUESTS, "alert-cooldown-seconds", 60) * SECOND_MILLIS);
    }

    /** What a review changed, for the reply: who was reviewed and their name. */
    private static final class Reviewed {
        final UUID playerId;
        final String name;

        Reviewed(UUID playerId, String name) {
            this.playerId = playerId;
            this.name = name;
        }
    }
}
