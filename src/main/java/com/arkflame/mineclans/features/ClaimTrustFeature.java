package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.claims.ClaimTrustRules.AddResult;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.providers.daos.sql.ClaimTrustDAO;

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

    public ClaimTrustFeature(MineClans plugin) {
        super(plugin, "trust", FEATURE);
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
        Faction clan = faction(player, true);
        if (clan == null) {
            return;
        }
        if (!active()) {
            disabled(player);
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
        boolean enemy = targetClan != null && (clan.getRelationType(targetClan.getId()) == RelationType.ENEMY
                || targetClan.getRelationType(clan.getId()) == RelationType.ENEMY);
        int max = maxTrusted();
        UUID clanId = clan.getId();
        UUID targetId = target.getUniqueId();
        String targetDisplay = target.getName();
        guardedWrite(player, clanId, () -> cache.add(clanId, targetId, self, member, enemy, max), result -> {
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
                case LIMIT_REACHED:
                default:
                    send(player, "limit", "%max%", String.valueOf(max));
                    break;
            }
        });
    }

    public void untrust(Player player, String targetName) {
        Faction clan = faction(player, true);
        if (clan == null) {
            return;
        }
        if (!active()) {
            disabled(player);
            return;
        }
        if (targetName == null || targetName.trim().isEmpty()) {
            send(player, "untrust-usage");
            return;
        }
        String name = targetName.trim();
        Player online = Bukkit.getPlayerExact(name);
        UUID targetId;
        String display;
        if (online != null) {
            targetId = online.getUniqueId();
            display = online.getName();
        } else {
            OfflinePlayer offline = Bukkit.getOfflinePlayer(name);
            targetId = offline.getUniqueId();
            display = name;
        }
        UUID clanId = clan.getId();
        guardedWrite(player, clanId, () -> cache.remove(clanId, targetId), removed -> send(player,
                removed ? "untrusted" : "not-trusted", "%player%", display));
    }

    public void list(Player player) {
        Faction clan = faction(player, false);
        if (clan == null) {
            return;
        }
        if (!active()) {
            disabled(player);
            return;
        }
        UUID clanId = clan.getId();
        query(player, () -> {
            cache.load(clanId);
            List<String> names = new ArrayList<>();
            for (UUID trusted : cache.snapshot(clanId)) {
                OfflinePlayer offline = Bukkit.getOfflinePlayer(trusted);
                names.add(offline.getName() != null ? offline.getName() : trusted.toString());
            }
            return names;
        }, names -> {
            if (names.isEmpty()) {
                send(player, "list-empty");
            } else {
                send(player, "list", "%players%", String.join(", ", names));
            }
        });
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
