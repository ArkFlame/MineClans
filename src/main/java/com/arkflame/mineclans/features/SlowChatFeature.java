package com.arkflame.mineclans.features;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.utils.ChatColors;

/**
 * Slow mode for clan and alliance chat: {@code /f slowchat <seconds|off>} lets a clan moderator or leader make each
 * member wait between messages. {@code /f slowchat} alone shows the current setting. Moderators and above are never
 * slowed. Slow mode is held in memory only, so a restart clears it; it is a short-term tool, not a saved setting.
 *
 * <p>The chat check runs on the async chat event, so it uses only the maps below and never touches the database.
 */
public final class SlowChatFeature extends FeatureCommand {
    public static final String PERMISSION = "mineclans.slowchat";
    static final String FEATURE = "slow-chat";

    /** Slow-mode seconds per clan. A clan with no entry, or 0, has no slow mode. */
    private static final Map<UUID, Integer> SECONDS = new ConcurrentHashMap<>();
    /** Time of each player's last slowed message. One entry per player who spoke in slow mode since start. */
    private static final Map<UUID, Long> LAST_SENT = new ConcurrentHashMap<>();
    private static final Object SEND_LOCK = new Object();
    /** How often reserve() prunes LAST_SENT. Pruning only frees memory: a stale entry already gives no wait. */
    static final long PRUNE_EVERY_MILLIS = 60_000L;
    /** Earliest time the next prune may run. Guarded by SEND_LOCK. */
    private static long nextPruneAt = Long.MIN_VALUE;
    /** Reads the feature switch. Tests replace it so reserve() can run without a server. */
    static volatile BooleanSupplier enabledCheck = SlowChatFeature::featureEnabled;

    public SlowChatFeature(MineClans plugin) {
        super(plugin, "slowchat", FEATURE);
    }

    @Override
    public void execute(Player player, String[] args) {
        if (refuseIfDisabled(player)) {
            return;
        }
        if (!player.hasPermission(PERMISSION)) {
            send(player, "slow-chat.no-permission");
            return;
        }
        if (args.length > 1) {
            send(player, "slow-chat.usage");
            return;
        }
        Faction clan = faction(player, args.length == 1);
        if (clan == null) {
            return;
        }
        if (args.length == 0) {
            int current = seconds(clan.getId());
            if (current == 0) {
                send(player, "slow-chat.off-status");
            } else {
                send(player, "slow-chat.status", "%seconds%", String.valueOf(current));
            }
            return;
        }
        int requested = SlowChatRules.parseSeconds(args[0]);
        if (requested < 0) {
            send(player, "slow-chat.invalid", "%max%", String.valueOf(SlowChatRules.MAX_SECONDS));
            return;
        }
        set(clan.getId(), requested);
        if (requested == 0) {
            send(player, "slow-chat.cleared");
        } else {
            send(player, "slow-chat.set", "%seconds%", String.valueOf(requested));
        }
    }

    @Override
    public List<String> complete(Player player, String[] args) {
        if (args.length == 1) {
            return Arrays.asList("off", "5", "10", "30", "60");
        }
        return Collections.emptyList();
    }

    /** Slow-mode seconds for a clan; 0 when slow mode is off. */
    public static int seconds(UUID clanId) {
        Integer seconds = clanId == null ? null : SECONDS.get(clanId);
        return seconds == null ? 0 : seconds;
    }

    static void set(UUID clanId, int seconds) {
        if (seconds <= 0) {
            SECONDS.remove(clanId);
        } else {
            SECONDS.put(clanId, seconds);
        }
    }

    /** Drops a clan's slow-mode setting when the clan is disbanded, so the entry does not outlive the clan. */
    public static void forget(UUID clanId) {
        if (clanId != null) {
            SECONDS.remove(clanId);
        }
    }

    /**
     * Gives back the slot {@link #reserve} took for a message that did not reach the clan, so a failed send does not
     * hold the player back. Only the send time {@code sentAt} that reserve recorded is undone; a newer send stays.
     */
    public static void release(UUID playerId, long sentAt) {
        if (playerId == null) {
            return;
        }
        synchronized (SEND_LOCK) {
            Long last = LAST_SENT.get(playerId);
            if (last != null && last.longValue() == sentAt) {
                LAST_SENT.remove(playerId);
            }
        }
    }

    /**
     * Checks one clan chat message. Returns 0 and records the send when the player may speak now. Returns the
     * milliseconds left to wait, and records nothing, when they must wait. A moderator or above passes with no
     * check. Slow mode that is off, or a disabled feature, returns 0 without recording.
     */
    public static long reserve(UUID clanId, UUID playerId, boolean moderatorOrAbove, long now) {
        if (moderatorOrAbove || clanId == null || playerId == null) {
            return 0;
        }
        int seconds = seconds(clanId);
        if (seconds <= 0 || !enabledCheck.getAsBoolean()) {
            return 0;
        }
        synchronized (SEND_LOCK) {
            if (now >= nextPruneAt) {
                pruneSent(LAST_SENT, now);
                nextPruneAt = now + PRUNE_EVERY_MILLIS;
            }
            Long lastSent = LAST_SENT.get(playerId);
            long last = lastSent == null ? SlowChatRules.NEVER : lastSent;
            long remaining = SlowChatRules.remainingMillis(last, now, seconds * 1000L);
            if (remaining > 0) {
                return remaining;
            }
            LAST_SENT.put(playerId, now);
            return 0;
        }
    }

    /**
     * Drops send times that are older than the longest window any clan can set. Such a send can no longer hold anyone
     * back, so only live waits stay in the map. Quit does not clear entries: that would let a relog skip the wait, the
     * same reasoning StuckFeature uses. Called under SEND_LOCK.
     */
    static void pruneSent(Map<UUID, Long> sent, long now) {
        long longestWindow = SlowChatRules.MAX_SECONDS * 1000L;
        sent.values().removeIf(lastSent -> now - lastSent >= longestWindow);
    }

    /** Number of players whose last slowed send is still recorded. For tests. */
    static int trackedSenders() {
        synchronized (SEND_LOCK) {
            return LAST_SENT.size();
        }
    }

    /** Forgets every recorded send so tests start from an empty map. */
    static void clearSendsForTests() {
        synchronized (SEND_LOCK) {
            LAST_SENT.clear();
            nextPruneAt = Long.MIN_VALUE;
        }
    }

    /** Tells a player their message was held back, on that player's own thread. */
    public static void notifyWait(MineClans plugin, Player player, long remainingMillis) {
        if (plugin == null || player == null) {
            return;
        }
        String seconds = String.valueOf(SlowChatRules.roundUpSeconds(remainingMillis));
        MineClans.runForEntity(player, () -> ChatColors.sendMessage(player,
                plugin.getMessages(player).getText("features.slow-chat.wait", "%seconds%", seconds)));
    }

    private static boolean featureEnabled() {
        MineClans plugin = MineClans.getInstance();
        return plugin != null && plugin.getConfigService() != null
                && plugin.getConfigService().isEnabled(FEATURE);
    }
}
