package com.arkflame.mineclans.models;

import java.util.Locale;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.buff.ActiveBuff;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.services.InviteExpiry;
import com.arkflame.mineclans.services.ClanLevelService;
import com.arkflame.mineclans.services.UpgradeType;
import com.arkflame.mineclans.services.UpgradesService;
import com.arkflame.mineclans.utils.Titles;
import com.arkflame.mineclans.utils.FactionNamingUtil;
import com.arkflame.mineclans.utils.LocationData;
import com.arkflame.mineclans.utils.LocationUtil;
import com.arkflame.mineclans.utils.MelodyUtil;
import com.arkflame.mineclans.utils.MelodyUtil.Melody;

import com.arkflame.mineclans.utils.ColorUtil;

public class Faction {
    // The ID
    private UUID id;

    // Members
    private Collection<UUID> members = ConcurrentHashMap.newKeySet();

    // Owner of the faction
    private UUID owner;

    // Invited members
    private final Map<UUID, Long> invited = new ConcurrentHashMap<>();

    // Friendly fire
    private boolean friendlyFire = false;

    // Faction Home
    private LocationData home;

    // Display name
    private String displayName;

    // Faction name
    private String name;

    // Short clan tag (stored raw, may carry colour codes); null when the clan has no tag.
    private volatile String tag;

    // Faction balance (economy integration)
    private volatile double balance;

    // Faction relations
    private Map<UUID, Relation> relations = new ConcurrentHashMap<>(); // UUID -> Relation

    // Faction chest permissions
    private Map<String, Boolean> chestPermissions = new ConcurrentHashMap<>(); // Role -> permission

    // Ranks
    private Map<UUID, Rank> ranks = new ConcurrentHashMap<>(); // UUID -> rank

    // Chest Inventory
    private final Map<Integer, String> chestPages = new ConcurrentHashMap<>();
    private final Map<UpgradeType, Integer> upgradeLevels = new ConcurrentHashMap<>();
    private final AtomicBoolean upgrading = new AtomicBoolean();

    // Focused Faction
    private UUID focusedFaction = null;

    // Kills
    private int kills = 0;
    private Collection<UUID> killedPlayers = ConcurrentHashMap.newKeySet();

    // Events Won
    private int eventsWon = 0;

    // Score
    private double score = 0;

    // Power
    private volatile int power = 0;
    // Cached max power; invalidated whenever members or upgrades change
    private volatile int maxPowerCache = -1;

    private volatile boolean receivedSubDuringUpdate = false;
    private volatile boolean editingChest = false;

    // Active Buffs
    private Collection<ActiveBuff> activeBuffs = ConcurrentHashMap.newKeySet();

    private boolean open = false;

    private Date creationDate = new Date();

    private String announcement = null;

    private String discord = null;

    private long lastRename = 0; // Time of the last rename in milliseconds
    private static final long RENAME_COOLDOWN = 60 * 1000; // Cooldown duration in milliseconds (e.g., 1 minute)

    private long lastRally = 0; // Time of the last rally in milliseconds
    private static final long RALLY_COOLDOWN = 5 * 1000; // Cooldown duration in milliseconds (e.g., 1 minute)
    private Location rally = null;

    public Faction(String name) {
        this.name = name.toLowerCase(Locale.ROOT);
        this.displayName = name;
    }

    public Faction(UUID id) {
        this.id = id;
    }

    public Faction(UUID id, UUID owner, String name, String displayName) {
        this.id = id;
        this.owner = owner;
        this.name = name.toLowerCase(Locale.ROOT);
        this.displayName = displayName;
    }

    public Faction setup(UUID id, UUID owner, String name, String displayName) {
        this.id = id;
        this.owner = owner;
        this.name = name.toLowerCase(Locale.ROOT);
        this.displayName = displayName;
        return this;
    }

    public Collection<UUID> getMembers() {
        return members;
    }

    public UUID getOwner() {
        return owner;
    }

    public void setOwner(UUID owner) {
        this.owner = owner;
    }

    public Collection<UUID> getInvited() {
        long now = System.currentTimeMillis();
        Collection<UUID> active = new ArrayList<>();
        invited.forEach((id, deadline) -> {
            if (InviteExpiry.active(deadline, now)) {
                active.add(id);
            } else {
                invited.remove(id, deadline);
            }
        });
        return active;
    }

    public boolean isFriendlyFire() {
        return friendlyFire;
    }

    public void setFriendlyFire(boolean friendlyFire) {
        this.friendlyFire = friendlyFire;
    }

    public LocationData getHome() {
        return home;
    }

    public void setHome(LocationData home) {
        this.home = home;
    }

    /** The cached clan tag as stored (raw, colour codes kept), or null when none is set. */
    public String getTag() {
        return tag;
    }

    public void setTag(String tag) {
        this.tag = tag;
    }

    public String getDisplayName() {
        if (displayName == null) {
            return "Loading";
        }
        return displayName;
    }

    public void setDisplayName(String displayName) {
        if (displayName == null) {
            throw new IllegalArgumentException("Invalid clan name");
        }
        String strippedName = ColorUtil.strip(displayName).toLowerCase(Locale.ROOT).trim();
        if (!strippedName.equals(name)) {
            throw new IllegalArgumentException(
                    "Invalid clan displayname: " + strippedName + " - " + name);
        }
        if (displayName.length() < 3 || displayName.length() > 32) {
            throw new IllegalArgumentException("Invalid clan name");
        }
        this.displayName = displayName;
    }

    public String getName() {
        if (name == null) {
            return "Loading";
        }
        return name;
    }

    /** Lowercase lookup name, or null while the faction is not loaded yet. */
    public String getNameIfKnown() {
        return name;
    }

    public void setName(String name) {
        FactionNamingUtil.checkName(name);
        this.displayName = name;
        this.name = name.toLowerCase(Locale.ROOT);
    }

    public double getBalance() {
        return balance;
    }

    public synchronized void setBalance(double balance) {
        if (!Double.isFinite(balance) || balance < 0) {
            return;
        }
        this.balance = balance;
        updateScore();
    }

    public Map<UUID, Relation> getRelations() {
        return relations;
    }

    public void setRelation(UUID factionId, Relation relation) {
        // A clan is never its own ally or enemy; a stored self row would override SAME_FACTION.
        if (factionId == null || factionId.equals(id)) {
            return;
        }
        this.relations.put(factionId, relation);
    }

    public void setRelations(Collection<Relation> relationsByFactionId) {
        for (Relation relation : relationsByFactionId) {
            setRelation(relation.getTargetFactionId(), relation);
        }
    }

    public Relation getRelation(UUID otherFactionId) {
        return relations.get(otherFactionId);
    }

    public RelationType getRelationType(UUID otherFactionId) {
        Relation relation = relations.get(otherFactionId);

        if (relation != null) {
            return relation.getRelationType();
        }
        if (otherFactionId.equals(id)) {
            return RelationType.SAME_FACTION;
        }
        return RelationType.NEUTRAL;
    }

    public RelationType getRelationType(Faction otherFaction) {
        if (otherFaction == null) {
            return RelationType.NEUTRAL;
        }
        return getRelationType(otherFaction.getId());
    }

    public Map<String, Boolean> getChestPermissions() {
        return chestPermissions;
    }

    public void setChestPermission(String role, boolean permission) {
        this.chestPermissions.put(role, permission);
    }

    public Map<UUID, Rank> getRanks() {
        return ranks;
    }

    public Rank getRank(UUID playerId) {
        return ranks.getOrDefault(playerId, Rank.RECRUIT);
    }

    public void setRank(UUID member, Rank rank) {
        this.ranks.put(member, rank);
    }

    public void invitePlayer(UUID id) {
        invitePlayer(id, 0);
    }

    public void invitePlayer(UUID id, long deadline) {
        this.invited.put(id, deadline);
    }

    public void uninvitePlayer(UUID id) {
        this.invited.remove(id);
    }

    public void addMember(UUID member) {
        this.members.add(member);
        // Make sure member is on faction
        FactionPlayer factionPlayer = MineClans.getInstance().getFactionPlayerManager().getOrLoad(member);
        if (factionPlayer != null) {
            if (factionPlayer.getFaction() != this) {
                factionPlayer.setFaction(this);
            }
        } else {
            // Server thread: the profile loads asynchronously, so apply membership once it arrives
            applyMembershipWhenLoaded(member);
        }
        maxPowerCache = -1;
        updateScore();
        updatePower();
    }

    private void applyMembershipWhenLoaded(UUID member) {
        UUID id = this.id;
        MineClans.getInstance().getFactionPlayerManager().preloadAsync(member)
                .thenAccept(loaded -> {
                    // Only claim a profile that has no clan yet; a removed or re-joined member is left alone
                    if (loaded != null && members.contains(member) && loaded.claimFactionIfUnset(id)) {
                        MineClans.getInstance().getFactionPlayerManager().saveAsync(loaded);
                    }
                })
                .exceptionally(error -> null);
    }

    public void removeMember(UUID member) {
        this.members.remove(member);
        maxPowerCache = -1;
        updateScore();
        updatePower();
    }

    public void setMembers(Collection<UUID> members) {
        this.members = members;
    }

    public void setInvited(Collection<UUID> invited) {
        this.invited.clear();
        invited.forEach(this::invitePlayer);
    }

    public void setInvitations(Map<UUID, Long> invited) {
        this.invited.clear();
        this.invited.putAll(invited);
    }

    public void disbandFaction() {
        this.members.clear();
        this.invited.clear();
        this.relations.clear();
        this.chestPermissions.clear();
        this.ranks.clear();
        this.upgradeLevels.clear();
        this.chestPages.clear();
        this.balance = 0;
        this.power = 0;
        this.maxPowerCache = -1;
    }

    public UUID getId() {
        return id;
    }

    public String getHomeString() {
        return LocationUtil.locationDataToString(home);
    }

    public Collection<UUID> getOnlineMembers() {
        Collection<UUID> onlineMembers = new ArrayList<>();
        for (UUID memberId : members) {
            Player player = Bukkit.getPlayer(memberId);
            if (player != null && player.isOnline()) {
                onlineMembers.add(memberId);
            }
        }
        return onlineMembers;
    }

    /**
     * @return the number of members currently online without allocating a list
     */
    public int getOnlineMemberCount() {
        int count = 0;
        for (UUID memberId : members) {
            Player player = Bukkit.getPlayer(memberId);
            if (player != null && player.isOnline()) {
                count++;
            }
        }
        return count;
    }

    public void setRanks(Map<UUID, Rank> ranks) {
        this.ranks = ranks;
    }

    public String getChestPage(int page) {
        return chestPages.get(page);
    }

    public void setChestPage(int page, String data) {
        if (data == null) chestPages.remove(page);
        else chestPages.put(page, data);
    }

    public int getUpgradeLevel(UpgradeType type) {
        return upgradeLevels.getOrDefault(type, 0);
    }

    public void setUpgradeLevel(UpgradeType type, int level) {
        upgradeLevels.merge(type, Math.max(0, level), Math::max);
        maxPowerCache = -1;
    }

    public void mergeUpgradeLevels(Map<UpgradeType, Integer> levels) {
        levels.forEach(this::setUpgradeLevel);
    }

    public boolean beginUpgrade() {
        return upgrading.compareAndSet(false, true);
    }

    public void endUpgrade() {
        upgrading.set(false);
    }

    private UpgradesService upgrades() {
        MineClans plugin = MineClans.getInstance();
        return plugin == null ? null : plugin.getUpgradesService();
    }

    private int upgradeEffect(UpgradeType type) {
        UpgradesService service = upgrades();
        return service == null ? 0 : service.effect(this, type);
    }

    public int getChestPageCount() {
        return Math.max(1, upgradeEffect(UpgradeType.CHEST_PAGES));
    }

    public int getMemberCap() {
        UpgradesService service = upgrades();
        int base = service == null ? Integer.MAX_VALUE : service.memberCap(this);
        if (base == Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        ClanLevelService levels = MineClans.getInstance() == null ? null
                : MineClans.getInstance().getClanLevelService();
        if (levels == null) {
            return base;
        }
        return (int) Math.min(Integer.MAX_VALUE, (long) base + levels.memberBonus(this));
    }

    public UUID getFocusedFaction() {
        return focusedFaction;
    }

    public void setFocusedFaction(UUID focusedFaction) {
        this.focusedFaction = focusedFaction;
    }

    public int getKills() {
        return kills;
    }

    public synchronized boolean addKill(UUID killedPlayerId) {
        return addKillReportingBefore(killedPlayerId).isPresent();
    }

    /**
     * Counts a kill and returns the clan's kill count it rose from, read under the same lock as the increment. Empty when
     * this victim was already counted. Callers that announce milestones must use this value: reading the count in a
     * separate call lets two concurrent kills report the same starting count and announce a milestone twice.
     */
    public synchronized OptionalInt addKillReportingBefore(UUID killedPlayerId) {
        // add() is the atomic check: a separate contains() check let two concurrent kills of one victim both count
        if (!killedPlayers.add(killedPlayerId)) {
            return OptionalInt.empty();
        }

        int before = kills;
        setKills(kills + 1);

        return OptionalInt.of(before);
    }

    public void setKills(int kills) {
        this.kills = kills;
        updateScore();
    }

    public int getEventsWon() {
        return eventsWon;
    }

    public void setEventsWon(int eventsWon) {
        this.eventsWon = eventsWon;
        updateScore();
    }

    public void addEventsWon() {
        setEventsWon(eventsWon + 1);
    }

    private double calculateScore() {
        ConfigWrapper config = MineClans.getInstance().getCfg();
        double killsWeight = config.getDouble("weights.kill");
        double moneyWeight = config.getDouble("weights.money");
        double memberCountWeight = config.getDouble("weights.member_count");
        double eventsWonWeight = config.getDouble("weights.events_won");

        double killsScore = kills * killsWeight;
        double moneyScore = balance * moneyWeight;
        double memberCountScore = members.size() * memberCountWeight;
        double eventsWonScore = eventsWon * eventsWonWeight;

        double score = killsScore + moneyScore + memberCountScore + eventsWonScore;
        return score;
    }

    public double getScore() {
        return this.score;
    }

    public void updateScore() {
        MineClans instance = MineClans.getInstance();
        if (instance == null || instance.getCfg() == null) {
            return;
        }
        double newScore = calculateScore();
        if (this.score != newScore) {
            this.score = newScore;
        }
    }

    public void giveEffects(Player player) {
        Iterator<ActiveBuff> iterator = activeBuffs.iterator();
        while (iterator.hasNext()) {
            ActiveBuff buff = iterator.next();
            if (buff.isActive()) {
                buff.giveEffectToPlayer(player);
            } else {
                iterator.remove();
            }
        }
    }

    public void removeEffects(Player player) {
        Iterator<ActiveBuff> iterator = activeBuffs.iterator();
        while (iterator.hasNext()) {
            ActiveBuff buff = iterator.next();
            if (buff.isActive()) {
                buff.removeEffectFromPlayer(player);
            } else {
                iterator.remove();
            }
        }
    }

    public ActiveBuff addBuff(ActiveBuff buff) {
        activeBuffs.add(buff);
        return buff;
    }

    public ActiveBuff removeBuff(ActiveBuff buff) {
        activeBuffs.remove(buff);
        return buff;
    }

    public Collection<ActiveBuff> getBuffs() {
        return activeBuffs;
    }

    public boolean isOpen() {
        return open;
    }

    /**
     * {@link SimpleDateFormat} is not thread-safe, so each thread gets its own
     * instance instead of allocating one per call.
     */
    private static final ThreadLocal<SimpleDateFormat> CREATION_DATE_FORMAT = ThreadLocal
            .withInitial(() -> new SimpleDateFormat("yyyy-MM-dd HH:mm:ss"));

    public String getCreationDate() {
        if (creationDate == null) {
            return "";
        }
        return CREATION_DATE_FORMAT.get().format(creationDate);
    }

    public String getAnnouncement() {
        return announcement;
    }

    public void setOpen(boolean open) {
        this.open = open;
    }

    public void setCreationDate(Date creationDate) {
        this.creationDate = creationDate;
    }

    public boolean setAnnouncement(String announcement) {
        // Check if the new discord link is different from the current one
        if (this.announcement == null ? announcement != null : !this.announcement.equals(announcement)) {
            this.announcement = announcement; // Update
            return true; // Indicate that the value has changed
        }
        return false; // Indicate that the value has not changed
    }

    public boolean setDiscord(String discord) {
        // Check if the new discord link is different from the current one
        if (this.discord == null ? discord != null : !this.discord.equals(discord)) {
            this.discord = discord; // Update
            return true; // Indicate that the value has changed
        }
        return false; // Indicate that the value has not changed
    }

    /**
     * The owner's name from a lookup the caller supplies, such as the clan player cache. Never touches Bukkit, so it is
     * safe on the server or entity thread. Returns whatever the lookup returns, which may be null.
     */
    public String getOwnerName(java.util.function.Function<UUID, String> knownName) {
        return knownName.apply(getOwner());
    }

    /** Bukkit lookup of the owner's name. Can block on a profile lookup: off the server thread only. */
    public String getOwnerName() {
        OfflinePlayer offlinePlayer = Bukkit.getOfflinePlayer(getOwner());
        if (offlinePlayer == null) {
            return "null";
        }
        return offlinePlayer.getName();
    }

    public String getDiscord() {
        return discord;
    }

    public boolean isRenameCooldown() {
        // Check if enough time has passed since the last rename
        long currentTime = System.currentTimeMillis();
        return (currentTime - lastRename) < RENAME_COOLDOWN;
    }

    /** True while the last rename is inside {@code cooldownMillis}, the window set in rename.yml. */
    public boolean isRenameCooldown(long cooldownMillis) {
        return com.arkflame.mineclans.services.RenameRules.inCooldown(lastRename, System.currentTimeMillis(),
                cooldownMillis);
    }

    public void setRenameCooldown() {
        // Set the time for the last rename to the current time
        lastRename = System.currentTimeMillis();
    }

    public boolean hasOnlineMembers() {
        return getOnlineMembers().size() > 0;
    }

    public void sendMessage(String msg) {
        forEachOnlinePlayer(player -> ChatColors.sendMessage(player, msg));
    }

    public void sendLocalizedMessage(String key, Object... placeholders) {
        forEachOnlinePlayer(player -> ChatColors.sendMessage(player,
                MineClans.getInstance().getMessages(player).getText(key, placeholders)));
    }

    public void forEachOnlinePlayer(Consumer<Player> action) {
        for (UUID uuid : getMembers()) {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null) {
                continue;
            }
            MineClans.runForEntity(player, () -> {
                if (player.isOnline()) {
                    action.accept(player);
                }
            });
        }
    }

    public boolean isInvited(Player player) {
        Long deadline = invited.get(player.getUniqueId());
        return deadline != null && InviteExpiry.active(deadline, System.currentTimeMillis());
    }

    public boolean isEditingChest() {
        return editingChest;
    }

    public void setReceivedSubDuringUpdate(boolean receivedSubDuringUpdate) {
        this.receivedSubDuringUpdate = receivedSubDuringUpdate;
    }

    public boolean isReceivedSubDuringUpdate() {
        return receivedSubDuringUpdate;
    }

    // Send message, title, melody
    public void sendMessageTitleMelody(String message, String title, String subtitle, int fadeIn, int stay, int fadeOut,
            Melody melody) {
        forEachOnlinePlayer(player -> {
            ChatColors.sendMessage(player, message);
            Titles.sendTitle(player, title, subtitle, fadeIn, stay, fadeOut);
            MelodyUtil.playMelody(MineClans.getInstance(), player, melody);
        });
    }

    public void setEditingChest(boolean b) {
        editingChest = b;
    }

    public int getPower() {
        return power;
    }

    /** Base hard claim cap, in chunks, before any Power Cap upgrade effect. */
    public static final long BASE_CLAIM_LIMIT = 40L;

    public int getClaimLimit() {
        MineClans plugin = MineClans.getInstance();
        com.arkflame.mineclans.services.ConfigService configs = plugin == null ? null : plugin.getConfigService();
        boolean powerCapRaisesLimit = configs == null
                || configs.getBoolean("claims", "power-cap-upgrade-raises-claim-limit", true);
        return claimLimit(power, upgradeEffect(UpgradeType.POWER_CAP), powerCapRaisesLimit, powerEnabled());
    }

    /**
     * The power switch ({@code power.enabled}, default true). When false, power gates nothing: no claim cap,
     * no raids, no death loss, no power display.
     */
    public static boolean powerEnabled() {
        MineClans plugin = MineClans.getInstance();
        com.arkflame.mineclans.services.ConfigService configs = plugin == null ? null : plugin.getConfigService();
        return configs == null || configs.getBoolean("power", "enabled", true);
    }

    /**
     * Pure claim cap: {@code min(40 + powerCapEffect, power)} when the Power Cap upgrade raises the limit,
     * otherwise {@code min(40, power)}. A negative power yields a negative limit, as before.
     */
    public static int claimLimit(int power, long powerCapEffect, boolean powerCapRaisesLimit) {
        return claimLimit(power, powerCapEffect, powerCapRaisesLimit, true);
    }

    /**
     * Claim cap with the power switch. With {@code powerEnabled} false the cap is the plain hard cap
     * ({@code 40 + powerCapEffect} when the upgrade raises it, else 40) and power no longer limits it.
     */
    public static int claimLimit(int power, long powerCapEffect, boolean powerCapRaisesLimit, boolean powerEnabled) {
        long base = BASE_CLAIM_LIMIT + (powerCapRaisesLimit ? powerCapEffect : 0L);
        return (int) (powerEnabled ? Math.min(base, power) : base);
    }

    public void updatePower() {
        List<Double> memberPower = new ArrayList<>();
        for (UUID uuid : getMembers()) {
            FactionPlayer player = MineClans.getInstance().getAPI().getFactionPlayer(uuid);
            if (player != null) {
                memberPower.add(player.getPower());
            }
        }
        power = sumMemberPower(memberPower);
    }

    /** Clan total: member powers add up as doubles and truncate once at the end. */
    static int sumMemberPower(List<Double> powers) {
        double total = 0D;
        for (double p : powers) {
            total += p;
        }
        return (int) total;
    }

    /**
     * Invalidates the cached maximum power; call after member power caps change.
     */
    public void invalidateMaxPower() {
        maxPowerCache = -1;
    }

    public int getMaxPower() {
        int cached = maxPowerCache;
        if (cached >= 0) {
            return cached;
        }
        int maxPower = 0;
        for (UUID uuid : getMembers()) {
            FactionPlayer player = MineClans.getInstance().getAPI().getFactionPlayer(uuid);
            if (player != null) {
                maxPower += player.getMaxPower();
            } else {
                // A member profile is still unloaded, so the sum would be too low.
                // Return the current estimate without caching it.
                return (int) Math.min(Integer.MAX_VALUE,
                        (long) maxPower + upgradeEffect(UpgradeType.POWER_CAP));
            }
        }
        int result = (int) Math.min(Integer.MAX_VALUE, (long) maxPower + upgradeEffect(UpgradeType.POWER_CAP));
        maxPowerCache = result;
        return result;
    }

    public boolean canBeRaided() {
        com.arkflame.mineclans.services.ConfigService configs = MineClans.getInstance().getConfigService();
        boolean claimsRule = configs != null
                && configs.getBoolean("claims", "overclaim-when-power-below-claims", false);
        return com.arkflame.mineclans.claims.ClaimRules.canOverclaim(getPower(), getClaimedLandCount(), claimsRule,
                powerEnabled());
    }

    public int getClaimedLandCount() {
        return MineClans.getInstance().getClaimedChunks().getClaimedChunkCount(id);
    }

    public boolean isMember(UUID playerId) {
        return getMembers().contains(playerId);
    }

    public boolean isFocusedFaction(UUID id2) {
        return getFocusedFaction() != null && getFocusedFaction().equals(id2);
    }

    public boolean hasRallyCooldown() {
        long currentTime = System.currentTimeMillis();
        if (currentTime - lastRally >= RALLY_COOLDOWN) {
            return false;
        }
        return true;
    }

    public void setRally(Location location) {
        this.rally = location;
        this.lastRally = System.currentTimeMillis();
        for (UUID uuid : getOnlineMembers()) {
            Player otherPlayer = Bukkit.getPlayer(uuid);
            if (otherPlayer != null && otherPlayer.isOnline()) {
                MineClans.runForEntity(otherPlayer,
                        () -> MineClans.getInstance().getProtocolLibHook().showFakeBeacon(otherPlayer, location));
            }
        }
    }

    public Location getRallyPoint() {
        return rally;
    }
}
