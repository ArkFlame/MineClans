package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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

    private final MineClans plugin;
    private final LongSupplier clock;
    /** Per clan and kind: the last-sent time. All reads and writes go through its atomic per-clan operations. */
    private final ClaimAlertCooldowns cooldowns = new ClaimAlertCooldowns();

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

    /** Read-only check of the cooldown slot for one clan and kind. */
    private boolean cooldownOpen(Kind kind, UUID clanId) {
        return cooldowns.isOpen(clanId, kind, clock.getAsLong(), cooldownMillis());
    }

    /**
     * Claims the cooldown slot if it is due. Check, record and prune are one atomic step inside
     * {@link ClaimAlertCooldowns}, so two threads cannot both win and a prune cannot drop a clan mid-send.
     */
    private boolean markSent(Kind kind, UUID clanId, long now, long cooldown) {
        return cooldowns.tryClaim(clanId, kind, now, cooldown);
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
