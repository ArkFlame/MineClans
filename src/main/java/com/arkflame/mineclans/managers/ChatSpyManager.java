package com.arkflame.mineclans.managers;

import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;

/**
 * Tracks which staff members are spying on faction and alliance chat.
 * State is in memory only: spying is a session toggle, not persisted data,
 * so no database access is involved.
 */
public final class ChatSpyManager {

    public static final String PERMISSION = "mineclans.chatspy";

    private static final ChatSpyManager INSTANCE = new ChatSpyManager();

    private final ChatSpyState spies = new ChatSpyState();

    private ChatSpyManager() {
    }

    public static ChatSpyManager getInstance() {
        return INSTANCE;
    }

    public boolean isSpying(UUID playerId) {
        return spies.isSpying(playerId);
    }

    /**
     * Flips the spy state for a player.
     *
     * @return true if the player is now spying, false if spying was turned off
     */
    public boolean toggle(UUID playerId) {
        return spies.toggle(playerId);
    }

    /** Ends spying for a player who left the server. Called from the quit listener. */
    public void forget(UUID playerId) {
        spies.forget(playerId);
    }

    /** Pure rule: a spy sees faction chat from every faction except their own. */
    public static boolean shouldReceive(boolean spying, UUID spyFactionId, UUID senderFactionId) {
        if (!spying || senderFactionId == null) {
            return false;
        }
        return !senderFactionId.equals(spyFactionId);
    }

    /**
     * The whole per-player gate used by {@link #notifySpies}: the player must still be spying, must still hold the
     * staff permission, and must not be in the sender's clan. A null spy clan (no clan) is not the sender's clan.
     */
    static boolean shouldNotify(boolean spying, boolean permitted, UUID spyFactionId, UUID senderFactionId) {
        return permitted && shouldReceive(spying, spyFactionId, senderFactionId);
    }

    /**
     * Sends a copy of a faction or alliance message to every online spy whose
     * faction is not the sender's. Called after the message was delivered.
     */
    public void notifySpies(Player sender, Faction senderFaction, boolean alliance, String message) {
        notifySpies(sender, senderFaction, alliance ? "ALLIANCE" : "FACTION", message);
    }

    /** Same as above with an explicit channel label, for example TRUCE. */
    public void notifySpies(Player sender, Faction senderFaction, String type, String message) {
        if (spies.isEmpty() || senderFaction == null) {
            // isEmpty is the cheap early exit: no spy means no formatting and no online scan.
            return;
        }
        MineClans mineClans = MineClans.getInstance();
        String text = mineClans.getMessages().getText("features.chatspy.format",
                "%type%", type,
                "%faction%", senderFaction.getDisplayName(),
                "%player%", sender.getName(),
                "%message%", message);

        UUID senderFactionId = senderFaction.getId();
        for (Player spy : Bukkit.getOnlinePlayers()) {
            UUID spyId = spy.getUniqueId();
            if (!spies.isSpying(spyId) || !spy.hasPermission(PERMISSION)) {
                continue;
            }
            Faction spyFaction = mineClans.getAPI().getFaction(spy);
            UUID spyFactionId = spyFaction == null ? null : spyFaction.getId();
            if (shouldNotify(true, true, spyFactionId, senderFactionId)) {
                MineClans.runForEntity(spy, () -> spy.sendMessage(text));
            }
        }
    }
}
