package com.arkflame.mineclans.features;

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
 * Runs on the event thread: it reads the clan from the cache only and never loads from the database. Messages go to
 * each member on that member's own thread.
 */
public final class ClaimAlertFeature {

    public static final String FEATURE = "claim-alerts";

    private final MineClans plugin;
    private final LongSupplier clock;
    private final Map<String, Long> lastSent = new ConcurrentHashMap<>();

    public ClaimAlertFeature(MineClans plugin) {
        this(plugin, System::currentTimeMillis);
    }

    ClaimAlertFeature(MineClans plugin, LongSupplier clock) {
        this.plugin = plugin;
        this.clock = clock;
    }

    /** A player was denied a build, break or block use in the clan's claim. */
    public void raid(Player actor, UUID clanId, int x, int z) {
        if (actor == null || !enabledFor("raid-alerts")) {
            return;
        }
        notifyClan(Kind.RAID, clanId, "features.claim-alerts.raid",
                "%player%", actor.getName(), "%x%", String.valueOf(x), "%z%", String.valueOf(z));
    }

    /** A player entered a chunk claimed by the clan. Same-team players are ignored by the rule. */
    public void intrusion(Player actor, UUID clanId, boolean sameTeam, int x, int z) {
        if (actor == null || !ClaimAlertRules.isIntrusion(sameTeam, clanId) || !enabledFor("intrusion-alerts")) {
            return;
        }
        notifyClan(Kind.INTRUSION, clanId, "features.claim-alerts.intrusion",
                "%player%", actor.getName(), "%x%", String.valueOf(x), "%z%", String.valueOf(z));
    }

    private boolean enabledFor(String toggle) {
        return FeatureCommand.enabled(plugin.getConfigService(), FEATURE)
                && plugin.getConfigService().getBoolean(FEATURE, toggle, true);
    }

    private void notifyClan(Kind kind, UUID clanId, String key, String... replacements) {
        if (clanId == null) {
            return;
        }
        Faction clan = plugin.getFactionManager().getFactionIfCached(clanId);
        if (clan == null) {
            return;
        }
        long now = clock.getAsLong();
        long cooldown = ClaimAlertRules.cooldownMillis(
                plugin.getConfigService().getInt(FEATURE, "cooldown-seconds", 60));
        String slot = ClaimAlertRules.cooldownKey(kind, clanId);
        // Check and record under the map's compute lock so two threads cannot both pass the cooldown
        boolean[] send = new boolean[1];
        lastSent.compute(slot, (ignored, last) -> {
            if (ClaimAlertRules.shouldSend(last, now, cooldown)) {
                send[0] = true;
                return now;
            }
            return last;
        });
        if (!send[0]) {
            return;
        }
        boolean moderatorsOnly = plugin.getConfigService().getBoolean(FEATURE, "moderators-only", false);
        for (UUID memberId : clan.getOnlineMembers()) {
            Rank rank = clan.getRank(memberId);
            boolean moderatorOrAbove = rank != null && !rank.isLowerThan(Rank.MODERATOR);
            if (!ClaimAlertRules.isRecipient(moderatorOrAbove, moderatorsOnly)) {
                continue;
            }
            Player member = Bukkit.getPlayer(memberId);
            if (member == null) {
                continue;
            }
            MineClans.runForEntity(member, () -> ChatColors.sendMessage(member,
                    plugin.getMessages(member).getText(key, replacements)));
        }
    }
}
