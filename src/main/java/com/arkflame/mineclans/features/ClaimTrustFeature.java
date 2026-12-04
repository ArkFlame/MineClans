package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.claims.ClaimTrustRules;
import com.arkflame.mineclans.claims.ClaimTrustRules.AddResult;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.providers.daos.sql.ClaimTrustDAO;
import com.arkflame.mineclans.providers.daos.sql.FactionPlayerDAO;

/**
 * {@code /f trust}, {@code /f untrust} and {@code /f trusted}: a clan moderator grants a non-member build, break and
 * interact access inside the clan's claims. Settings live in trust.yml. Rows are stored per clan in the claim trust
 * table; the listener reads the in-memory copy from {@link ClaimTrustCache} on the event thread and never waits on
 * the database.
 */
public final class ClaimTrustFeature extends FeatureCommand {

    public static final String FEATURE = "trust";

    private final ClaimTrustCache cache;
    /** Clans whose list is being loaded in the background, so one load runs at a time per clan. */
    private final Set<UUID> pending = ConcurrentHashMap.newKeySet();
    /** Names seen for trusted UUIDs, so tab completion and the list never need a name lookup on the main thread. */
    private final Map<UUID, String> names = new ConcurrentHashMap<>();
    /** Most names kept; past it the map is emptied and refills from profile lookups as trusted players are listed. */
    static final int MAX_REMEMBERED_NAMES = 4096;

    public ClaimTrustFeature(MineClans plugin) {
        this(plugin, new PluginFeatureSeam(plugin));
    }

    /** Test constructor: argument checks run through the seam, so the plugin may be null. */
    ClaimTrustFeature(MineClans plugin, FeatureSeam seam) {
        super(plugin, seam, "trust", FEATURE);
        this.cache = new ClaimTrustCache(new DaoStore(plugin));
    }

    /** trust.yml {@code enabled}. Read on every call so a config reload takes effect at once. */
    public boolean active() {
        return enabled();
    }

    /**
     * Trust for the listener. Null while the clan's list is not loaded; then a background load starts and the caller
     * denies with the loading message. Never touches the database on the calling thread.
     */
    public Boolean cachedTrust(UUID playerId, UUID clanId) {
        if (!active()) {
            return Boolean.FALSE;
        }
        Boolean trusted = cache.cachedTrust(playerId, clanId);
        if (trusted == null) {
            warm(clanId);
        }
        return trusted;
    }

    /** Starts a background load of a clan's list. Safe from any thread; a second call while loading is a no-op. */
    public void warm(UUID clanId) {
        if (clanId == null || cache.isLoaded(clanId) || !pending.add(clanId)) {
            return;
        }
        plugin.getDatabaseExecutor().supply(() -> {
            cache.load(clanId);
            return null;
        }).whenComplete((ignored, error) -> pending.remove(clanId));
    }

    /** Called by the join path after a player becomes a clan member: stored trust for them is cleared. */
    public void forgetPlayer(UUID playerId) {
        cache.forgetPlayer(playerId);
    }

    /** Called by the disband path after the purge: the clan's list leaves memory. */
    public void forgetClan(UUID clanId) {
        cache.forgetClan(clanId);
    }

    @Override
    public void execute(Player player, String[] args) {
        list(player);
    }

    public void trust(Player player, String targetName) {
        Faction clan = gate(player, true);
        if (clan == null) {
            return;
        }
        if (targetName == null || targetName.trim().isEmpty()) {
            send(player, "trust-usage");
            return;
        }
        Player target = Bukkit.getPlayerExact(targetName.trim());
        if (target == null) {
            send(player, "not-online");
            return;
        }
        FactionPlayer targetMember = plugin.getFactionPlayerManager().getIfCached(target.getUniqueId());
        if (targetMember == null) {
            plugin.getFactionPlayerManager().preloadPlayerAsync(target.getUniqueId());
            send(player, "loading");
            return;
        }
        Faction targetClan = targetMember.getFaction();
        boolean self = target.getUniqueId().equals(player.getUniqueId());
        boolean member = targetClan != null && clan.getId().equals(targetClan.getId());
        boolean enemy = targetClan != null && ClaimTrustRules.enemyEitherWay(
                clan.getRelationType(targetClan.getId()) == RelationType.ENEMY,
                targetClan.getRelationType(clan.getId()) == RelationType.ENEMY);
        int max = maxTrusted();
        UUID clanId = clan.getId();
        UUID targetId = target.getUniqueId();
        String targetDisplay = target.getName();
        remember(names, target.getUniqueId(), targetDisplay);
        UUID senderId = player.getUniqueId();
        guardedWrite(player, clanId, () -> addIfStillMember(plugin.getDatabaseProvider().getFactionPlayerDAO(), cache,
                senderId, clanId, targetId, self, member, enemy, max), result -> {
            switch (result) {
                case ADDED:
                    send(player, "trusted", "%player%", targetDisplay);
                    break;
                case SELF:
                    send(player, "self");
                    break;
                case MEMBER:
                    send(player, "member", "%player%", targetDisplay);
                    break;
                case ENEMY:
                    send(player, "enemy");
                    break;
                case ALREADY_TRUSTED:
                    send(player, "already", "%player%", targetDisplay);
                    break;
                case NOT_MEMBER:
                    send(player, "clan-gone");
                    break;
                case LIMIT_REACHED:
                default:
                    send(player, "limit", "%max%", String.valueOf(max));
                    break;
            }
        });
    }

    /**
     * Database lane. Grants trust only while the sender still belongs to {@code clanId}. The command checked the clan on
     * the server thread, so a sender who left in between must not add trust for the clan they left.
     */
    static AddResult addIfStillMember(FactionPlayerDAO players, ClaimTrustCache cache, UUID senderId, UUID clanId,
            UUID targetId, boolean self, boolean member, boolean enemy, int max) {
        if (!players.isMemberOf(senderId, clanId)) {
            return AddResult.NOT_MEMBER;
        }
        return cache.add(clanId, targetId, self, member, enemy, max);
    }

    public void untrust(Player player, String targetName) {
        Faction clan = gate(player, true);
        if (clan == null) {
            return;
        }
        if (targetName == null || targetName.trim().isEmpty()) {
            send(player, "untrust-usage");
            return;
        }
        String name = targetName.trim();
        // Only a local map read happens here. An offline name is matched against the clan's own trusted UUIDs on the
        // database thread, so no name-to-UUID lookup (which can block on a profile service) runs on the main thread.
        Player online = Bukkit.getPlayerExact(name);
        UUID onlineId = online == null ? null : online.getUniqueId();
        String onlineName = online == null ? null : online.getName();
        UUID clanId = clan.getId();
        guardedWrite(player, clanId, () -> {
            UUID targetId = onlineId != null ? onlineId : trustedIdNamed(clanId, name);
            if (targetId == null) {
                return new Outcome(false, name);
            }
            return new Outcome(cache.remove(clanId, targetId), onlineName != null ? onlineName : name);
        }, outcome -> send(player, outcome.changed ? "untrusted" : "not-trusted", "%player%", outcome.display));
    }

    /** Result of an untrust: whether a grant was removed, and the name to show. */
    private static final class Outcome {
        final boolean changed;
        final String display;

        Outcome(boolean changed, String display) {
            this.changed = changed;
            this.display = display;
        }
    }

    /**
     * The trusted player of this clan with the given name, or null. Database thread only: the list is loaded first and
     * names come from the UUIDs, never from a name lookup.
     */
    private UUID trustedIdNamed(UUID clanId, String name) {
        cache.load(clanId);
        for (UUID trusted : cache.snapshot(clanId)) {
            String known = displayName(trusted);
            if (known != null && known.equalsIgnoreCase(name)) {
                return trusted;
            }
        }
        return null;
    }

    /**
     * A trusted player's name from their UUID, remembered for tab completion. Database thread only, since an offline
     * UUID lookup may read the server's profile cache.
     */
    private String displayName(UUID playerId) {
        String known = names.get(playerId);
        if (known == null) {
            known = Bukkit.getOfflinePlayer(playerId).getName();
            if (known != null) {
                remember(names, playerId, known);
            }
        }
        return known;
    }

    /**
     * Stores one name. A full map is emptied before a new UUID goes in, so the cache cannot grow past
     * {@link #MAX_REMEMBERED_NAMES} for the life of the server. A name already present is overwritten without clearing.
     */
    static void remember(Map<UUID, String> names, UUID playerId, String name) {
        if (names.size() >= MAX_REMEMBERED_NAMES && !names.containsKey(playerId)) {
            names.clear();
        }
        names.put(playerId, name);
    }

    /** {@code /f trusted [page]}: the clan's trusted names, sorted, one page of {@link ClaimTrustRules#PAGE_SIZE}. */
    public void list(Player player) {
        list(player, null);
    }

    public void list(Player player, String pageArg) {
        Faction clan = gate(player, false);
        if (clan == null) {
            return;
        }
        UUID clanId = clan.getId();
        int requested = parsePage(pageArg);
        query(player, () -> {
            cache.load(clanId);
            List<String> all = new ArrayList<>();
            for (UUID trusted : cache.snapshot(clanId)) {
                String known = displayName(trusted);
                all.add(known != null ? known : trusted.toString());
            }
            Collections.sort(all, String.CASE_INSENSITIVE_ORDER);
            return all;
        }, all -> {
            if (all.isEmpty()) {
                send(player, "list-empty");
                return;
            }
            int page = ClaimTrustRules.shownPage(requested, all.size());
            int pages = ClaimTrustRules.pageCount(all.size());
            String shown = String.join(", ", all.subList(ClaimTrustRules.pageStart(page),
                    ClaimTrustRules.pageEnd(page, all.size())));
            if (pages == 1) {
                send(player, "list", "%players%", shown);
            } else {
                send(player, "list-page", "%players%", shown, "%page%", String.valueOf(page), "%pages%",
                        String.valueOf(pages));
            }
        });
    }

    private static int parsePage(String arg) {
        if (arg == null || arg.trim().isEmpty()) {
            return 1;
        }
        try {
            return Integer.parseInt(arg.trim());
        } catch (NumberFormatException notANumber) {
            return 1;
        }
    }

    /**
     * Tab completion for {@code /f untrust}: the trusted names already known from memory, so the menu never performs a
     * lookup. Also starts the clan's list loading for the next keystroke. Main thread safe.
     */
    public List<String> completeUntrust(Player player) {
        FactionPlayer member = member(player);
        Faction clan = member == null ? null : member.getFaction();
        if (clan == null) {
            return new ArrayList<>();
        }
        warm(clan.getId());
        List<String> out = new ArrayList<>();
        for (UUID trusted : cache.snapshot(clan.getId())) {
            String known = names.get(trusted);
            if (known != null) {
                out.add(known);
            }
        }
        return out;
    }

    /** The configured per-clan limit from trust.yml, clamped by the rule class. */
    private int maxTrusted() {
        return plugin.getConfigService().getInt(FEATURE, "max-trusted-per-clan", 25);
    }

    /** The database side of the cache, always through the current provider. */
    private static final class DaoStore implements ClaimTrustCache.Store {
        private final MineClans plugin;

        DaoStore(MineClans plugin) {
            this.plugin = plugin;
        }

        private ClaimTrustDAO dao() {
            return plugin.getDatabaseProvider().getClaimTrustDAO();
        }

        @Override
        public Set<UUID> load(UUID clanId) {
            return dao().trustedBy(clanId);
        }

        @Override
        public void add(UUID clanId, UUID playerId) {
            dao().add(clanId, playerId);
        }

        @Override
        public int remove(UUID clanId, UUID playerId) {
            return dao().remove(clanId, playerId);
        }

        @Override
        public void deleteByPlayer(UUID playerId) {
            dao().deleteByPlayer(playerId);
        }
    }
}
