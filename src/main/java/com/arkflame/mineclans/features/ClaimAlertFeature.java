package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.claims.ClaimAlertRules;
import com.arkflame.mineclans.claims.ClaimAlertRules.Kind;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.utils.ChatColors;

/**
 * Tells a clan's online members when someone touches its land: an outsider stopped from changing blocks in a claim
 * (raid), or an enemy or clanless player walking into a claimed chunk (intrusion). Each clan hears about each kind at
 * most once per cooldown, so a busy border does not flood chat. Settings live in claim-alerts.yml.
 *
 * <p>Runs on the event thread: it reads the clan from the cache only and never loads from the database. The cooldown
 * is read first with no allocation, because a denied or crossing event reaches here far more often than an alert is
 * sent. The cooldown is only spent when at least one member is online to receive the alert. Messages go to each
 * member on that member's own thread.
 */
public final class ClaimAlertFeature {

    public static final String FEATURE = "claim-alerts";

    /** Marks a clan's kind slot as never sent. Times are epoch millis, so this value can never be a real send. */
    private static final long NEVER = Long.MIN_VALUE;

    private final MineClans plugin;
    private final LongSupplier clock;
    /** Per clan: the last-sent time of each {@link Kind}, indexed by ordinal. Guarded by synchronizing on the array. */
    private final Map<UUID, long[]> lastSent = new ConcurrentHashMap<>();

    public ClaimAlertFeature(MineClans plugin) {
        this(plugin, System::currentTimeMillis);
    }

    ClaimAlertFeature(MineClans plugin, LongSupplier clock) {
        this.plugin = plugin;
        this.clock = clock;
    }

    /** A player was denied a build, break or block use in the clan's claim. */
    public void raid(Player actor, UUID clanId, int x, int z) {
        if (actor == null || clanId == null || !enabledFor("raid-alerts") || !cooldownOpen(Kind.RAID, clanId)) {
            return;
        }
        notifyClan(Kind.RAID, clanId, "features.claim-alerts.raid", actor.getName(), x, z);
    }

    /** A player entered a chunk claimed by the clan. Same-team players are ignored by the rule. */
    public void intrusion(Player actor, UUID clanId, boolean sameTeam, int x, int z) {
        if (actor == null || !ClaimAlertRules.isIntrusion(sameTeam, clanId) || !enabledFor("intrusion-alerts")
                || !cooldownOpen(Kind.INTRUSION, clanId)) {
            return;
        }
        notifyClan(Kind.INTRUSION, clanId, "features.claim-alerts.intrusion", actor.getName(), x, z);
    }

    private boolean enabledFor(String toggle) {
        return FeatureCommand.enabled(plugin.getConfigService(), FEATURE)
                && plugin.getConfigService().getBoolean(FEATURE, toggle, true);
    }

    private long cooldownMillis() {
        return ClaimAlertRules.cooldownMillis(plugin.getConfigService().getInt(FEATURE, "cooldown-seconds", 60));
    }

    /** Read-only, allocation-free check of the cooldown slot for one clan and kind. */
    private boolean cooldownOpen(Kind kind, UUID clanId) {
        long[] slots = lastSent.get(clanId);
        if (slots == null) {
            return true;
        }
        long now = clock.getAsLong();
        long cooldown = cooldownMillis();
        int slot = kind.ordinal();
        synchronized (slots) {
            return ClaimAlertRules.due(slots[slot] != NEVER, slots[slot], now, cooldown);
        }
    }

    /** Claims the cooldown slot if it is due. The check and the write happen under one lock, so two threads cannot both win. */
    private boolean markSent(Kind kind, UUID clanId, long now, long cooldown) {
        pruneExpiredClans(now, cooldown);
        long[] slots = lastSent.computeIfAbsent(clanId, ignored -> {
            long[] fresh = new long[Kind.values().length];
            Arrays.fill(fresh, NEVER);
            return fresh;
        });
        int slot = kind.ordinal();
        synchronized (slots) {
            if (!ClaimAlertRules.due(slots[slot] != NEVER, slots[slot], now, cooldown)) {
                return false;
            }
            slots[slot] = now;
            return true;
        }
    }

    /**
     * Drops clans whose every cooldown has passed once the map grows past {@link ClaimAlertRules#MAX_TRACKED_CLANS}.
     * Without this the map kept one entry for every clan that ever had an alert, until restart. A dropped clan is
     * treated as never alerted, which is the same answer an expired slot gives.
     */
    private void pruneExpiredClans(long now, long cooldown) {
        if (lastSent.size() <= ClaimAlertRules.MAX_TRACKED_CLANS) {
            return;
        }
        lastSent.values().removeIf(slots -> {
            synchronized (slots) {
                return ClaimAlertRules.allSlotsDue(slots, NEVER, now, cooldown);
            }
        });
    }

    private void notifyClan(Kind kind, UUID clanId, String key, String playerName, int x, int z) {
        Faction clan = plugin.getFactionManager().getFactionIfCached(clanId);
        if (clan == null) {
            return;
        }
        boolean moderatorsOnly = plugin.getConfigService().getBoolean(FEATURE, "moderators-only", false);
        List<Player> recipients = new ArrayList<>();
        for (UUID memberId : clan.getOnlineMembers()) {
            Rank rank = clan.getRank(memberId);
            boolean moderatorOrAbove = rank != null && !rank.isLowerThan(Rank.MODERATOR);
            if (!ClaimAlertRules.isRecipient(moderatorOrAbove, moderatorsOnly)) {
                continue;
            }
            Player member = Bukkit.getPlayer(memberId);
            if (member != null) {
                recipients.add(member);
            }
        }
        if (recipients.isEmpty()) {
            // Nobody to tell: keep the cooldown free so the next event that does have a listener is not silenced.
            return;
        }
        if (!markSent(kind, clanId, clock.getAsLong(), cooldownMillis())) {
            return;
        }
        String[] replacements = { "%player%", playerName, "%x%", String.valueOf(x), "%z%", String.valueOf(z) };
        for (Player member : recipients) {
            MineClans.runForEntity(member, () -> ChatColors.sendMessage(member,
                    plugin.getMessages(member).getText(key, replacements)));
        }
    }
}
