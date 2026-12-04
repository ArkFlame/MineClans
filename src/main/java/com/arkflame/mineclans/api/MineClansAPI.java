package com.arkflame.mineclans.api;

import java.util.Map;
import java.util.UUID;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.events.ClaimEvent;
import com.arkflame.mineclans.api.events.FactionCreateEvent;
import com.arkflame.mineclans.api.events.FactionDisbandEvent;
import com.arkflame.mineclans.api.events.MemberJoinEvent;
import com.arkflame.mineclans.api.events.MemberLeaveEvent;
import com.arkflame.mineclans.api.results.AddDeathResult;
import com.arkflame.mineclans.api.results.AddEventsWonResult;
import com.arkflame.mineclans.api.results.AddKillResult;
import com.arkflame.mineclans.api.results.AnnouncementResult;
import com.arkflame.mineclans.api.results.ClaimResult;
import com.arkflame.mineclans.api.results.CreateResult;
import com.arkflame.mineclans.api.results.DepositResult;
import com.arkflame.mineclans.api.results.DisbandResult;
import com.arkflame.mineclans.api.results.DiscordResult;
import com.arkflame.mineclans.api.results.FactionChatResult;
import com.arkflame.mineclans.api.results.FocusResult;
import com.arkflame.mineclans.api.results.FriendlyFireResult;
import com.arkflame.mineclans.api.results.HomeResult;
import com.arkflame.mineclans.api.results.InviteResult;
import com.arkflame.mineclans.api.results.JoinResult;
import com.arkflame.mineclans.api.results.KickResult;
import com.arkflame.mineclans.api.results.OpenChestResult;
import com.arkflame.mineclans.api.results.OpenResult;
import com.arkflame.mineclans.api.results.RallyResult;
import com.arkflame.mineclans.api.results.RankChangeResult;
import com.arkflame.mineclans.api.results.RenameDisplayResult;
import com.arkflame.mineclans.api.results.RenameResult;
import com.arkflame.mineclans.api.results.SetHomeResult;
import com.arkflame.mineclans.api.results.SetRelationResult;
import com.arkflame.mineclans.api.results.ToggleChatResult;
import com.arkflame.mineclans.api.results.TransferResult;
import com.arkflame.mineclans.api.results.UninviteResult;
import com.arkflame.mineclans.api.results.WithdrawResult;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.events.ClanEvent;
import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.managers.FactionPlayerManager;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.redis.RedisProvider;
import com.arkflame.mineclans.utils.LocationData;

/*
 * MineClans API
 * 
 * Make sure to access asynchronously
 * 
 */
public class MineClansAPI {
    private final ApiContext ctx;
    private final ClanMemberOps members;
    private final ClanLifecycleOps lifecycle;
    private final ClanChatOps chat;
    private final ClanProfileOps profile;
    private final ClanRelationOps relation;
    private final ClanChestOps chest;
    private final ClanCombatOps combat;
    private final ClanBankOps bank;
    private final ClanClaimOps claim;
    private final ClanDisplayOps display;

    public MineClansAPI(FactionManager factionManager, FactionPlayerManager factionPlayerManager,
            DatabaseProvider provider, RedisProvider redisProvider) {
        this.ctx = new ApiContext(factionManager, factionPlayerManager, provider, redisProvider);
        this.ctx.facade = this;
        this.members = new ClanMemberOps(ctx);
        this.lifecycle = new ClanLifecycleOps(ctx);
        this.chat = new ClanChatOps(ctx);
        this.profile = new ClanProfileOps(ctx);
        this.relation = new ClanRelationOps(ctx);
        this.chest = new ClanChestOps(ctx);
        this.combat = new ClanCombatOps(ctx);
        this.bank = new ClanBankOps(ctx);
        this.claim = new ClanClaimOps(ctx);
        this.display = new ClanDisplayOps(ctx);
    }

    public Faction getFaction(Player player) {
        return ctx.getFaction(player);
    }

    public Faction getFaction(String name) {
        return ctx.getFaction(name);
    }

    public Faction getFaction(UUID id) {
        return ctx.factionManager.getFaction(id);
    }

    public FactionPlayer getFactionPlayer(UUID uuid) {
        return ctx.getFactionPlayer(uuid);
    }

    public FactionPlayer getFactionPlayer(Player player) {
        return ctx.getFactionPlayer(player);
    }

    public FactionPlayer getFactionPlayer(String name) {
        return ctx.getFactionPlayer(name);
    }

    public InviteResult invite(Player player, String toInvite) {
        return members.invite(player, toInvite);
    }

    public UninviteResult uninvite(Player player, String toUninvite) {
        return members.uninvite(player, toUninvite);
    }

    /**
     * Creates a new clan for the player. Fires a cancellable
     * {@link com.arkflame.mineclans.api.events.FactionCreateEvent} first, so a
     * listener can veto creation by cancelling it. Call off the main thread.
     *
     * @param player      the future clan leader
     * @param factionName the requested clan name
     * @return the creation result, including {@code CANCELLED} when an event
     *         listener vetoed the request
     */
    public CreateResult create(Player player, String factionName) {
        return lifecycle.create(player, factionName);
    }

    /**
     * Disbands the player's clan after firing a cancellable
     * {@link com.arkflame.mineclans.api.events.FactionDisbandEvent}. All claims,
     * members and scores are removed. Call off the main thread.
     *
     * @param player the clan leader requesting the disband
     * The creation fee owed back is {@link DisbandResult#getRefund()}; pay it with
     * {@link #refundCreationFeeAsync(java.util.UUID, double)}, which never blocks the caller.
     *
     * @return the disband result, including {@code CANCELLED} when vetoed
     */
    public DisbandResult disband(Player player) {
        return lifecycle.disband(player);
    }

    /**
     * Pays a disband refund to the clan owner. Non-blocking: returns at once from any thread, including a region
     * thread. The Vault deposit runs on the server thread and the future completes there; hop back to your own region
     * before touching players. Completes {@code false} when the amount is not positive, there is no economy, or the
     * deposit failed.
     */
    public java.util.concurrent.CompletableFuture<Boolean> refundCreationFeeAsync(java.util.UUID owner, double amount) {
        return lifecycle.refundCreationFeeAsync(owner, amount);
    }

    public TransferResult transfer(Player player, String newOwnerName) {
        return lifecycle.transfer(player, newOwnerName);
    }

    public RenameResult rename(Player player, String newName) {
        return lifecycle.rename(player, newName);
    }

    public RenameDisplayResult renameDisplay(Player player, String displayName) {
        return lifecycle.renameDisplay(player, displayName);
    }

    public ToggleChatResult toggleChat(Player player) {
        return chat.toggleChat(player);
    }

    /**
     * Sets the chat channel for this session, for {@code /f chat <f|a|t|public>}.
     * The mode lives on the cached FactionPlayer and resets on restart.
     */
    public ToggleChatResult setChatMode(Player player, ToggleChatResult.ToggleChatState mode) {
        return chat.setChatMode(player, mode);
    }

    public FactionChatResult sendFactionMessage(Player player, String message) {
        return chat.sendFactionMessage(player, message);
    }

    public FactionChatResult sendAllianceMessage(Player player, String message) {
        return chat.sendAllianceMessage(player, message);
    }

    /**
     * Truce chat reaches the sender's clan and every clan in truce with it.
     * Truced clans on other servers are not reached: the redis bridge has no
     * truce route.
     */
    public FactionChatResult sendTruceMessage(Player player, String message) {
        return chat.sendTruceMessage(player, message);
    }

    public FriendlyFireResult toggleFriendlyFire(Player player) {
        return profile.toggleFriendlyFire(player);
    }

    public SetHomeResult setHome(Player player, LocationData homeLocation) {
        return profile.setHome(player, homeLocation);
    }

    /** As {@link #setHome(Player, LocationData)}, but the caller already fired the cancellable HomeChangeEvent. */
    public SetHomeResult setHomeAfterEvent(Player player, LocationData homeLocation) {
        return profile.setHome(player, homeLocation, false);
    }

    public HomeResult getHome(Player player) {
        return profile.getHome(player);
    }

    public SetRelationResult setRelation(Player player, String otherFactionName, String relationName) {
        return relation.setRelation(player, otherFactionName, relationName);
    }

    public RelationType getRelation(Player player, String otherFactionName) {
        return relation.getRelation(player, otherFactionName);
    }

    public RankChangeResult promote(Player player, String playerName) {
        return members.promote(player, playerName);
    }

    /** Promotes to an explicit rank (strictly below the sender's, never LEADER); null means one step. */
    public RankChangeResult promote(Player player, String playerName, com.arkflame.mineclans.enums.Rank rank) {
        return members.promote(player, playerName, rank);
    }

    public RankChangeResult demote(Player senderPlayer, String targetName) {
        return members.demote(senderPlayer, targetName);
    }

    /** Demotes to an explicit rank (strictly below the target's current rank); null means one step. */
    public RankChangeResult demote(Player senderPlayer, String targetName, com.arkflame.mineclans.enums.Rank rank) {
        return members.demote(senderPlayer, targetName, rank);
    }

    /**
     * Joins a clan, firing a cancellable
     * {@link com.arkflame.mineclans.api.events.MemberJoinEvent} before any state
     * changes. Call off the main thread.
     *
     * @param player      the joining player
     * @param factionName the clan to join
     * @return the join result, including {@code CANCELLED} when vetoed
     */
    public JoinResult join(Player player, String factionName) {
        return members.join(player, factionName);
    }

    public KickResult kick(String playerName) {
        return members.kick(playerName);
    }

    /**
     * Removes a member from a clan. A null {@code kicker} means the player is
     * leaving voluntarily. On success a {@link com.arkflame.mineclans.api.events.MemberLeaveEvent}
     * is fired. Call off the main thread.
     *
     * @param kicker     the acting moderator, or null for a self-leave
     * @param playerName the target player name
     * @return the kick/leave result
     */
    public KickResult kick(Player kicker, String playerName) {
        return members.kick(kicker, playerName);
    }

    public OpenChestResult openChest(Player player) {
        return chest.openChest(player);
    }

    public FocusResult focus(Player player, String factionName) {
        return combat.focus(player, factionName);
    }

    /**
     * Withdraws from the clan bank into the player's wallet.
     * <p>
     * <b>Blocking.</b> The Vault call runs on the server thread and this call waits for it. Call it only from an async
     * or database thread. On the server thread it runs inline. On a Folia region thread it waits for the global thread,
     * which can deadlock. From any other thread use {@link #withdrawAsync}.
     */
    public WithdrawResult withdraw(Player player, double amount) {
        return bank.withdraw(player, amount);
    }

    /**
     * Non-blocking {@link #withdraw}. The work runs on the database lane and the future completes with the same result.
     * Safe from any thread.
     */
    public java.util.concurrent.CompletableFuture<WithdrawResult> withdrawAsync(Player player, double amount) {
        return bank.withdrawAsync(player, amount);
    }

    /**
     * Deposits from the player's wallet into the clan bank.
     * <p>
     * <b>Blocking.</b> Same thread rule as {@link #withdraw}: async or database threads only. From any other thread
     * use {@link #depositAsync}.
     */
    public DepositResult deposit(Player player, double amount) {
        return bank.deposit(player, amount);
    }

    /** Non-blocking {@link #deposit}. The work runs on the database lane. Safe from any thread. */
    public java.util.concurrent.CompletableFuture<DepositResult> depositAsync(Player player, double amount) {
        return bank.depositAsync(player, amount);
    }

    public void updatePower(FactionPlayer player, double amount, boolean publishUpdate) {
        combat.updatePower(player, amount, publishUpdate);
    }

    public void regeneratePower(Map<FactionPlayer, Double> updates) {
        combat.regeneratePower(updates);
    }

    public void updatePower(Player player, double amount, boolean publishUpdate) {
        combat.updatePower(player, amount, publishUpdate);
    }

    public AddKillResult addKill(Player player, Player killed) {
        return combat.addKill(player, killed);
    }

    public int getKills(Player player) {
        return combat.getKills(player);
    }

    public AddEventsWonResult addEvenstsWon(Player player) {
        return combat.addEvenstsWon(player);
    }

    public int getEventsWon(Player player) {
        return combat.getEventsWon(player);
    }

    public ClanEvent getCurrentEvent() {
        return combat.getCurrentEvent();
    }

    public DiscordResult setDiscord(Player player, String discordLink) {
        return profile.setDiscord(player, discordLink);
    }

    public AnnouncementResult setAnnouncement(Player player, String announcement) {
        return profile.setAnnouncement(player, announcement);
    }

    public OpenResult toggleOpen(Player player) {
        return profile.toggleOpen(player);
    }

    public AddDeathResult addDeath(Player player) {
        return combat.addDeath(player);
    }

    public boolean startChestUpdate(Faction faction) {
        return chest.startChestUpdate(faction);
    }

    public void endChestUpdate(Faction faction, int page, String data) {
        chest.endChestUpdate(faction, page, data);
    }

    public ClaimedChunks getClaimedChunks() {
        return MineClans.getInstance().getClaimedChunks();
    }

    /**
     * Cache-only variant of {@link #isSameTeam(Player, UUID)} for hot paths such
     * as movement listeners: it never triggers a database load.
     *
     * @param player     the viewer
     * @param toFactionId the faction owning the chunk
     * @return true when the player is known to belong to that faction
     */
    public boolean isSameTeamCached(Player player, UUID toFactionId) {
        return claim.isSameTeamCached(player, toFactionId);
    }

    public boolean isSameTeam(Player player, UUID toFactionId) {
        return claim.isSameTeam(player, toFactionId);
    }

    /**
     * Unclaims a single chunk and fires a cancellable {@link ClaimEvent} first.
     *
     * @param player      the acting player, may be null for console/admin actions
     * @param factionId   the clan the acting player expects to own the chunk
     * @param x           chunk X coordinate
     * @param z           chunk Z coordinate
     * @param worldName   world holding the chunk
     * @return true when the chunk was unclaimed
     */
    public boolean unclaimChunk(Player player, UUID factionId, int x, int z, String worldName) {
        return claim.unclaimChunk(player, factionId, x, z, worldName);
    }

    public ClaimResult claimChunk(UUID claimingFaction, int x, int z, String worldName, boolean publishUpdate) {
        return claim.claimChunk(claimingFaction, x, z, worldName, publishUpdate);
    }

    /**
     * Claims a chunk, firing a cancellable
     * {@link com.arkflame.mineclans.api.events.ClaimEvent} first.
     *
     * @param player         the acting player, may be null for API calls
     * @param claimingFaction the clan claiming the chunk
     * @param x              chunk X coordinate
     * @param z              chunk Z coordinate
     * @param worldName      world holding the chunk
     * @param publishUpdate  whether to persist and broadcast the claim
     * @return the claim result, including {@code CANCELLED} when vetoed
     */
    public ClaimResult claimChunk(Player player, UUID claimingFaction, int x, int z, String worldName,
            boolean publishUpdate) {
        return claim.claimChunk(player, claimingFaction, x, z, worldName, publishUpdate);
    }

    /**
     * As {@link #claimChunk(Player, UUID, int, int, String, boolean)}, with the WorldGuard answer for this chunk
     * supplied by the caller (resolved on the thread that owns the region). A cell the caller never resolved must be
     * answered as overlapping (fail closed), as {@code OverlapMemo.failClosed()} does. Safe on a database thread: this
     * never asks WorldGuard.
     */
    public ClaimResult claimChunk(Player player, UUID claimingFaction, int x, int z, String worldName,
            boolean publishUpdate, java.util.function.Predicate<com.arkflame.mineclans.claims.ClaimFillRules.Cell> worldGuardOverlaps) {
        return claim.claimChunk(player, claimingFaction, x, z, worldName, publishUpdate, worldGuardOverlaps);
    }

    /**
     * All-or-nothing claim of several chunks, written in one transaction. Call from a database thread. Nothing is
     * claimed unless the result is {@link ClaimResult#SUCCESS}.
     */
    public ClaimResult claimChunks(Player player, UUID claimingFaction,
            java.util.List<com.arkflame.mineclans.claims.ClaimFillRules.Cell> cells, String worldName) {
        return claim.claimChunks(player, claimingFaction, cells, worldName);
    }

    /**
     * As {@link #claimChunks(Player, UUID, java.util.List, String)}, with the WorldGuard answer for each cell supplied
     * by the caller (resolved on the region thread). Call from a database thread; this never asks WorldGuard.
     */
    public ClaimResult claimChunks(Player player, UUID claimingFaction,
            java.util.List<com.arkflame.mineclans.claims.ClaimFillRules.Cell> cells, String worldName,
            java.util.function.Predicate<com.arkflame.mineclans.claims.ClaimFillRules.Cell> worldGuardOverlaps) {
        return claim.claimChunks(player, claimingFaction, cells, worldName, worldGuardOverlaps);
    }

    public ClaimResult canBeClaimed(UUID claimingFactionId, int x, int z, String worldName) {
        return claim.canBeClaimed(claimingFactionId, x, z, worldName);
    }

    public String getFactionDisplayName(UUID factionId) {
        return display.getFactionDisplayName(factionId);
    }

    public String getFactionDisplayName(Player target) {
        return display.getFactionDisplayName(target);
    }

    public String getRankStars(UUID uniqueId) {
        return display.getRankStars(uniqueId);
    }

    public String getRelationColor(Player viewer, Player target) {
        return display.getRelationColor(viewer, target);
    }

    public boolean isFocusedFaction(Player viewer, Player target) {
        return display.isFocusedFaction(viewer, target);
    }

    public RallyResult rally(Player player) {
        return combat.rally(player);
    }

    public Faction getFaction(Block block) {
        ChunkCoordinate chunk = getClaimedChunks().getChunkAt(block);
        if (chunk == null) {
            return null;
        }
        Faction faction = getFaction(chunk.getFactionId());
        if (faction == null) {
            return null;
        }
        return faction;
    }

    public Faction getFactionByPlayer(UUID uniqueId) {
        FactionPlayer factionPlayer = getFactionPlayer(uniqueId);
        if (factionPlayer == null) {
            return null;
        }
        return factionPlayer.getFaction();
    }

}
