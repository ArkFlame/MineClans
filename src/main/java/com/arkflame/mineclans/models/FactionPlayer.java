package com.arkflame.mineclans.models;

import java.util.Date;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.configuration.Configuration;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.ToggleChatResult;
import com.arkflame.mineclans.api.results.ToggleChatResult.ToggleChatState;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.menus.EnteringType;
import com.arkflame.mineclans.services.BankPromptState;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;

public class FactionPlayer {
    private UUID playerId;
    private volatile UUID factionId;
    private volatile String name;
    private Date joinDate;
    private Date lastActive;
    private int kills = 0;
    private int deaths = 0;
    private volatile ToggleChatResult.ToggleChatState chat = ToggleChatState.DISABLED;
    private Collection<UUID> killedPlayers = new HashSet<>();
    /** The one pending bank amount prompt; see {@link BankPromptState}. */
    private final BankPromptState<EnteringType> bankPrompt = new BankPromptState<>();
    private long lastHomeRequest = 0;
    private volatile double power = 1;
    private volatile int maxPower = 10;

    // Rank Benefits
    // Enabled by commands, effectively applied or not if condition is met
    private boolean flying = false;
    private boolean godMode = false;
    private boolean canReceiveDamage = true;

    private boolean isMapViewer = true;

    public FactionPlayer(UUID playerId) {
        this.playerId = playerId;
        this.name = null;
        this.factionId = null;
        this.joinDate = null;
        this.lastActive = null;
    }

    public FactionPlayer(String name) {
        this.playerId = null;
        this.name = name;
        this.factionId = null;
        this.joinDate = null;
        this.lastActive = null;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public void setId(UUID playerId) {
        this.playerId = playerId;
    }

    public Faction getFaction() {
        UUID id = factionId;
        if (id == null) {
            return null;
        }
        Faction faction = MineClans.getInstance().getFactionManager().getFaction(id);
        // Faction stopped existing
        if (faction == null) {
            if (MineClans.isServerTickThread()) {
                return null;
            }
            factionId = null;
            return null;
        }
        // No longer member
        if (!faction.isMember(playerId)) {
            setFaction(null);
            return null;
        }
        return faction;
    }

    public Faction getFactionIfCached() {
        UUID id = factionId;
        if (id == null) {
            return null;
        }
        Faction faction = MineClans.getInstance().getFactionManager().getFactionIfCached(id);
        if (faction == null) {
            MineClans.getInstance().getFactionManager().preloadFactionAsync(id);
        }
        return faction != null && faction.isMember(playerId) ? faction : null;
    }

    public void setFaction(Faction faction) {
        if (faction == null) {
            this.factionId = null;
        } else {
            this.factionId = faction.getId();
            // Make sure player is a member
            if (!faction.isMember(playerId)) {
                faction.addMember(playerId);
            }
        }
    }

    /**
     * Assigns a clan only when this profile currently has none. Used when a
     * membership was granted before the profile finished loading.
     *
     * @return true if the clan was assigned
     */
    public synchronized boolean claimFactionIfUnset(UUID newFactionId) {
        if (newFactionId == null || this.factionId != null) {
            return false;
        }
        this.factionId = newFactionId;
        return true;
    }

    /** Raw stored clan id, without any faction lookup or cleanup. */
    public UUID getFactionIdRaw() {
        return factionId;
    }

    private UUID getFactionId() {
        // Faction stopped existing
        if (factionId != null && MineClans.getInstance().getFactionManager().getFaction(factionId) == null
                && !MineClans.isServerTickThread()) {
            return factionId = null;
        }
        return factionId;
    }

    public void setFactionId(UUID factionId) {
        this.factionId = factionId;
    }

    public void setFactionId(String factionId) {
        if (factionId == null) {
            this.factionId = null;
            return;
        }
        setFactionId(UUID.fromString(factionId));
    }

    public Rank getRank() {
        Faction faction = getFaction();
        if (faction == null) {
            return Rank.RECRUIT;
        }
        return faction.getRank(playerId);
    }

    public void setJoinDate(Date joinDate) {
        this.joinDate = joinDate;
    }

    public Date getJoinDate() {
        return joinDate;
    }

    public void setLastActive(Date lastActive) {
        this.lastActive = lastActive;
    }

    public Date getLastActive() {
        return lastActive;
    }

    public void updateLastActive() {
        this.lastActive = new Date();
    }

    public int getKills() {
        return kills;
    }

    public void setKills(int kills) {
        this.kills = kills;
    }

    public synchronized boolean addKill(UUID killedPlayerId) {
        if (!killedPlayers.add(killedPlayerId)) {
            return false;
        }

        kills++;

        return true;
    }

    public int getDeaths() {
        return deaths;
    }

    public void setDeaths(int deaths) {
        this.deaths = deaths;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Player getPlayer() {
        return Bukkit.getPlayer(playerId);
    }

    public void toggleChat() {
        this.chat = getChatMode().getNext();
    }

    /** Sets the chat channel for this session. NOT_IN_FACTION is stored as DISABLED. */
    public void setChatMode(ToggleChatResult.ToggleChatState mode) {
        this.chat = mode == null || mode == ToggleChatState.NOT_IN_FACTION ? ToggleChatState.DISABLED : mode;
    }

    public ToggleChatResult.ToggleChatState getChatMode() {
        return getFactionId() != null
                ? (chat == ToggleChatResult.ToggleChatState.NOT_IN_FACTION ? ToggleChatResult.ToggleChatState.DISABLED
                        : chat)
                : ToggleChatResult.ToggleChatState.NOT_IN_FACTION;
    }

    public boolean isOnline() {
        Player player = getPlayer();
        if (player == null) {
            return false;
        }
        return player.isOnline();
    }

    public void sendMessage(String msg) {
        Player player = getPlayer();
        if (player != null) {
            MineClans.runForEntity(player, () -> ChatColors.sendMessage(player, msg));
        }
    }

    public void sendLocalizedMessage(String key, String... placeholders) {
        Player player = getPlayer();
        if (player != null) {
            MineClans.runForEntity(player, () -> ChatColors.sendMessage(player,
                    MineClans.getInstance().getMessages(player).getText(key, placeholders)));
        }
    }

    /** Arms the chat amount prompt. @return the token that identifies this prompt for {@link #expireEnteringAmount} */
    public long setEnteringAmount(EnteringType type) {
        return bankPrompt.arm(type, System.currentTimeMillis());
    }

    /** @return the armed prompt type while its 30 second window is open, else null. Does not consume it. */
    public EnteringType getEnteringTypeIfValid() {
        return bankPrompt.peek(System.currentTimeMillis());
    }

    /** Takes the pending prompt for one typed amount; the prompt is gone afterwards. */
    public EnteringType consumeEnteringAmount() {
        return bankPrompt.consume(System.currentTimeMillis());
    }

    /** Clears the pending prompt (cancel word, quit, disband). */
    public void cancelEnteringAmount() {
        bankPrompt.cancel();
    }

    /** @return true when the prompt with this token was still pending and has now expired */
    public boolean expireEnteringAmount(long token) {
        return bankPrompt.expireIfCurrent(token);
    }

    public boolean shouldTeleportHome() {
        return System.currentTimeMillis() - lastHomeRequest < 2000;
    }

    public void requestHome() {
        this.lastHomeRequest = System.currentTimeMillis();
    }

    public double getPower() {
        return power;
    }

    public synchronized boolean addPower(double amount) {
        return setPower(power + amount);
    }

    public synchronized boolean setPower(double power) {
        if (!Double.isFinite(power)) {
            return false;
        }
        double oldPower = this.power;
        this.power = power;
        if (this.power > this.maxPower) {
            this.power = this.maxPower;
        }
        if (this.power < -10) {
            this.power = -10D;
        }
        if (oldPower == this.power) {
            return false;
        }
        return true;
    }

    public double getMaxPower() {
        return maxPower;
    }

    public void setMaxPower(int maxPower) {
        this.maxPower = maxPower;
        UUID id = factionId;
        // Plain cache lookup: resolving the faction here would trigger a load
        // while the player profile itself is still being read from SQL.
        Faction faction = id == null ? null
                : MineClans.getInstance().getFactionManager().getFactionIfCached(id);
        if (faction != null) {
            faction.invalidateMaxPower();
        }
    }

    public boolean updateMaxPower() {
        Player player = getPlayer();
        if (player == null) {
            return false;
        }
        Configuration config = MineClans.getInstance().getConfig();
        List<Integer> perms = config.getIntegerList("max_power_permissions");
        if (perms != null) {
            Collections.sort(perms, Collections.reverseOrder());
            for (int value : perms) {
                String permission = com.arkflame.mineclans.utils.PermissionNodes.power(value);
                if (player.hasPermission(permission)) {
                    if (this.maxPower != value) {
                        this.maxPower = value;
                        return true;
                    }
                    break;
                }
            }
        }
        return false;
    }

    public boolean isFlying() {
        return flying;
    }

    public void setFlying(boolean flying) {
        this.flying = flying;
    }

    public boolean isGodMode() {
        return godMode;
    }

    public void setGodMode(boolean godMode) {
        this.godMode = godMode;
    }

    public void setCanReceiveDamage(boolean b) {
        canReceiveDamage = b;
    }

    public boolean canReceiveDamage() {
        return canReceiveDamage;
    }

    public boolean isMapViewer() {
        return isMapViewer;
    }

    public void setMapViewer(boolean isMapViewer) {
        this.isMapViewer = isMapViewer;
    }
}
