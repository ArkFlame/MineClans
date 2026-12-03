package com.arkflame.mineclans.api;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.regex.Pattern;

import org.bukkit.ChatColor;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.menus.FactionChestPage;
import com.arkflame.mineclans.api.events.ClaimEvent;
import com.arkflame.mineclans.api.events.EventDispatcher;
import com.arkflame.mineclans.services.QuestService;
import com.arkflame.mineclans.hooks.WorldGuardReflectionUtil;
import com.arkflame.mineclans.api.events.FactionCreateEvent;
import com.arkflame.mineclans.api.events.FactionDisbandEvent;
import com.arkflame.mineclans.api.events.MemberJoinEvent;
import com.arkflame.mineclans.api.events.MemberLeaveEvent;
import com.arkflame.mineclans.api.events.BankTransactionEvent;
import com.arkflame.mineclans.api.events.FactionRenameEvent;
import com.arkflame.mineclans.api.events.HomeChangeEvent;
import com.arkflame.mineclans.api.events.RelationChangeEvent;
import com.arkflame.mineclans.api.events.WarDeclaredEvent;
import com.arkflame.mineclans.api.results.AddDeathResult;
import com.arkflame.mineclans.api.results.AddEventsWonResult;
import com.arkflame.mineclans.api.results.AddEventsWonResult.AddEventsWonResultType;
import com.arkflame.mineclans.api.results.AddKillResult;
import com.arkflame.mineclans.api.results.AddKillResult.AddKillResultType;
import com.arkflame.mineclans.api.results.AnnouncementResult;
import com.arkflame.mineclans.api.results.ClaimResult;
import com.arkflame.mineclans.api.results.CreateResult;
import com.arkflame.mineclans.api.results.CreateResult.CreateResultState;
import com.arkflame.mineclans.api.results.DepositResult;
import com.arkflame.mineclans.api.results.DepositResult.DepositResultType;
import com.arkflame.mineclans.api.results.DisbandResult;
import com.arkflame.mineclans.api.results.DisbandResult.DisbandResultState;
import com.arkflame.mineclans.api.results.DiscordResult;
import com.arkflame.mineclans.api.results.FactionChatResult;
import com.arkflame.mineclans.api.results.FocusResult;
import com.arkflame.mineclans.api.results.FocusResult.FocusResultType;
import com.arkflame.mineclans.api.results.FriendlyFireResult;
import com.arkflame.mineclans.api.results.HomeResult;
import com.arkflame.mineclans.api.results.HomeResult.HomeResultState;
import com.arkflame.mineclans.api.results.InviteResult;
import com.arkflame.mineclans.api.results.JoinResult;
import com.arkflame.mineclans.api.results.JoinResult.JoinResultState;
import com.arkflame.mineclans.api.results.KickResult;
import com.arkflame.mineclans.api.results.KickResult.KickResultType;
import com.arkflame.mineclans.api.results.OpenChestResult;
import com.arkflame.mineclans.api.results.OpenChestResult.OpenChestResultType;
import com.arkflame.mineclans.api.results.OpenResult;
import com.arkflame.mineclans.api.results.RallyResult;
import com.arkflame.mineclans.api.results.RallyResult.RallyResultType;
import com.arkflame.mineclans.api.results.RankChangeResult;
import com.arkflame.mineclans.api.results.RankChangeResult.RankChangeResultType;
import com.arkflame.mineclans.api.results.RenameDisplayResult;
import com.arkflame.mineclans.api.results.RenameDisplayResult.RenameDisplayResultState;
import com.arkflame.mineclans.api.results.RenameResult;
import com.arkflame.mineclans.api.results.RenameResult.RenameResultState;
import com.arkflame.mineclans.api.results.SetHomeResult;
import com.arkflame.mineclans.api.results.SetHomeResult.SetHomeResultState;
import com.arkflame.mineclans.api.results.SetRelationResult;
import com.arkflame.mineclans.api.results.ToggleChatResult;
import com.arkflame.mineclans.api.results.TransferResult;
import com.arkflame.mineclans.api.results.UninviteResult;
import com.arkflame.mineclans.api.results.WithdrawResult;
import com.arkflame.mineclans.api.results.WithdrawResult.WithdrawResultType;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.chat.ChatChannel;
import com.arkflame.mineclans.chat.ChatFormat;
import com.arkflame.mineclans.chat.ChatSettings;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.events.ClanEvent;
import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.managers.FactionPlayerManager;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.models.Relation;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.redis.RedisProvider;
import com.arkflame.mineclans.utils.FactionNamingUtil;
import com.arkflame.mineclans.utils.LocationData;
import com.arkflame.mineclans.utils.NameUtil;
import com.arkflame.mineclans.providers.DatabaseExecutor.CheckedRunnable;
import com.arkflame.mineclans.utils.RetryPolicy;
import java.util.concurrent.CompletableFuture;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;

/*
 * MineClans API
 * 
 * Make sure to access asynchronously
 * 
 */
public class MineClansAPI {
    /** Chest saves run on the database thread; retry transient SQL failures a few times with backoff. */
    static final int CHEST_SAVE_ATTEMPTS = 4;
    static final long CHEST_SAVE_BACKOFF_MILLIS = 200L;
    static final long CHEST_SAVE_MAX_BACKOFF_MILLIS = 2000L;

    /** Compiled once; {@code String#matches} recompiles on every call. */
    private static final Pattern DISCORD_LINK_PATTERN = Pattern
            .compile("^(https?://)?(www\\.)?(discord\\.gg|discord\\.com/invite)/[a-zA-Z0-9]{1,16}$");
    private final FactionManager factionManager;
    private final FactionPlayerManager factionPlayerManager;
    private final DatabaseProvider provider;
    private final RedisProvider redisProvider;

    public MineClansAPI(FactionManager factionManager, FactionPlayerManager factionPlayerManager,
            DatabaseProvider provider, RedisProvider redisProvider) {
        this.factionManager = factionManager;
        this.factionPlayerManager = factionPlayerManager;
        this.provider = provider;
        this.redisProvider = redisProvider;
    }

    public Faction getFaction(Player player) {
        if (player == null) {
            return null;
        }
        FactionPlayer factionPlayer = factionPlayerManager.getOrLoad(player.getUniqueId());
        return factionPlayer != null ? factionPlayer.getFaction() : null;
    }

    public Faction getFaction(String name) {
        return factionManager.getFaction(name);
    }

    public Faction getFaction(UUID id) {
        return factionManager.getFaction(id);
    }

    public FactionPlayer getFactionPlayer(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        return factionPlayerManager.getOrLoad(uuid);
    }

    public FactionPlayer getFactionPlayer(Player player) {
        if (player == null) {
            return null;
        }
        return getFactionPlayer(player.getUniqueId());
    }

    public FactionPlayer getFactionPlayer(String name) {
        if (name != null) {
            return factionPlayerManager.getOrLoad(name);
        }
        return null;
    }

    public InviteResult invite(Player player, String toInvite) {
        FactionPlayer factionPlayer = factionPlayerManager.getOrLoad(player.getUniqueId());
        if (factionPlayer == null) {
            return new InviteResult(InviteResult.InviteResultState.NO_FACTION);
        }
        Faction faction = factionPlayer.getFaction();

        if (faction == null) {
            return new InviteResult(InviteResult.InviteResultState.NO_FACTION);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.MODERATOR)) {
            return new InviteResult(InviteResult.InviteResultState.NO_PERMISSION);
        }

        FactionPlayer targetPlayer = factionPlayerManager.getOrLoad(toInvite);

        if (targetPlayer == null) {
            return new InviteResult(InviteResult.InviteResultState.PLAYER_NOT_FOUND, targetPlayer, faction);
        }

        UUID targetPlayerId = targetPlayer.getPlayerId();

        if (faction.getMembers().contains(targetPlayerId)) {
            return new InviteResult(InviteResult.InviteResultState.MEMBER_EXISTS, targetPlayer, faction);
        }

        if (provider.getInvitedDAO().isMemberInvited(faction.getId(), targetPlayerId)) {
            return new InviteResult(InviteResult.InviteResultState.ALREADY_INVITED, targetPlayer, faction);
        }

        long deadline = com.arkflame.mineclans.services.InviteExpiry.newDeadline();
        provider.getInvitedDAO().addInvitedMember(faction.getId(), targetPlayerId, deadline);
        factionManager.invitePlayerToFaction(faction.getId(), targetPlayerId, deadline);
        redisProvider.invite(faction.getId(), targetPlayerId, deadline);
        return new InviteResult(InviteResult.InviteResultState.SUCCESS, targetPlayer, faction);
    }

    public UninviteResult uninvite(Player player, String toUninvite) {
        if (toUninvite == null) {
            return new UninviteResult(UninviteResult.UninviteResultState.NULL_NAME);
        }

        FactionPlayer factionPlayer = factionPlayerManager.getOrLoad(player.getUniqueId());
        if (factionPlayer == null) {
            return new UninviteResult(UninviteResult.UninviteResultState.NO_FACTION);
        }
        Faction faction = factionPlayer.getFaction();

        if (faction == null) {
            return new UninviteResult(UninviteResult.UninviteResultState.NO_FACTION);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.MODERATOR)) {
            return new UninviteResult(UninviteResult.UninviteResultState.NO_PERMISSION);
        }

        FactionPlayer targetPlayer = factionPlayerManager.getOrLoad(toUninvite);

        if (targetPlayer == null) {
            return new UninviteResult(UninviteResult.UninviteResultState.PLAYER_NOT_FOUND);
        }

        UUID targetPlayerId = targetPlayer.getPlayerId();

        if (!provider.getInvitedDAO().isMemberInvited(faction.getId(), targetPlayerId)) {
            return new UninviteResult(UninviteResult.UninviteResultState.NOT_INVITED);
        }

        factionManager.uninvitePlayerFromFaction(faction.getId(), targetPlayerId);
        provider.getInvitedDAO().removeInvitedMember(faction.getId(), targetPlayerId);
        redisProvider.uninvite(faction.getId(), targetPlayerId);
        return new UninviteResult(UninviteResult.UninviteResultState.SUCCESS);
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
        if (factionName == null) {
            return new CreateResult(CreateResultState.NULL_NAME, null);
        }

        if (!FactionNamingUtil.isValidName(factionName)) {
            return new CreateResult(CreateResultState.INVALID_NAME, null);
        }

        FactionPlayer factionPlayer = factionPlayerManager.getOrLoad(player.getUniqueId());
        if (factionPlayer == null) {
            return new CreateResult(CreateResultState.ERROR, null);
        }
        Faction faction = factionPlayer.getFaction();
        if (faction != null) {
            return new CreateResult(CreateResultState.ALREADY_HAVE_FACTION, null);
        }

        if (factionManager.getFaction(factionName) != null) {
            return new CreateResult(CreateResultState.FACTION_EXISTS, null);
        }

        FactionCreateEvent createEvent = EventDispatcher.fire(
                new FactionCreateEvent(player, factionName, null));
        if (createEvent.isCancelled()) {
            return new CreateResult(CreateResultState.CANCELLED, null);
        }

        try {
            // Create the faction
            faction = factionManager.createFaction(player.getUniqueId(), factionName);
            if (faction == null) {
                return new CreateResult(CreateResultState.FACTION_EXISTS, null);
            }
            redisProvider.createFaction(faction.getId(), player.getUniqueId(), factionName);

            // Add player to faction
            factionManager.addPlayer(faction.getId(), player.getUniqueId());
            redisProvider.addPlayer(faction.getId(), player.getUniqueId());

            // Save to database
            factionManager.saveFactionToDatabase(faction);

            // Save member to database
            provider.getMemberDAO().addMember(faction.getId(), player.getUniqueId());

            // Update player's faction
            factionPlayerManager.updateFaction(factionPlayer.getPlayerId(), faction);
            redisProvider.updateFaction(factionPlayer.getPlayerId(), faction.getName());

            // Update Rank
            factionPlayerManager.updateRank(factionPlayer.getPlayerId(), Rank.LEADER);
            factionPlayerManager.save(factionPlayer);
            provider.getRanksDAO().setRank(factionPlayer.getPlayerId(), Rank.LEADER);
            redisProvider.updateRank(factionPlayer.getPlayerId(), Rank.LEADER);
        } catch (IllegalArgumentException ex) {
            return new CreateResult(CreateResultState.ERROR, faction);
        }

        return new CreateResult(CreateResultState.SUCCESS, faction);
    }

    /**
     * Disbands the player's clan after firing a cancellable
     * {@link com.arkflame.mineclans.api.events.FactionDisbandEvent}. All claims,
     * members and scores are removed. Call off the main thread.
     *
     * @param player the clan leader requesting the disband
     * @return the disband result, including {@code CANCELLED} when vetoed
     */
    public DisbandResult disband(Player player) {
        FactionPlayer factionPlayer = factionPlayerManager.getOrLoad(player.getUniqueId());
        if (factionPlayer == null) {
            return new DisbandResult(DisbandResultState.NO_FACTION);
        }
        Faction faction = factionPlayer.getFaction();
        if (faction == null) {
            return new DisbandResult(DisbandResultState.NO_FACTION);
        }
        if (factionPlayer.getRank().isLowerThan(Rank.LEADER)) {
            return new DisbandResult(DisbandResultState.NO_PERMISSION, faction);
        }
        FactionDisbandEvent disbandEvent = EventDispatcher.fire(
                new FactionDisbandEvent(player, faction, false));
        if (disbandEvent.isCancelled()) {
            return new DisbandResult(DisbandResultState.CANCELLED, faction);
        }
        MineClans.getInstance().getClaimedChunks().unclaimAllChunks(faction.getId());
        factionPlayerManager.updateFaction(factionPlayer.getPlayerId(), null);
        factionPlayerManager.save(factionPlayer);
        for (UUID uuid : faction.getMembers()) {
            factionPlayerManager.updateFaction(uuid, null);
            factionPlayerManager.updateRank(uuid, Rank.RECRUIT);
            factionPlayerManager.save(uuid);
            provider.getRanksDAO().setRank(uuid, Rank.RECRUIT);
            redisProvider.updateRank(uuid, Rank.RECRUIT);
            redisProvider.updateFaction(uuid, null);
        }
        factionManager.disbandFaction(faction.getId());
        // removeFactionFromDatabase already deletes the score row, so only the
        // leaderboard cache needs invalidating here.
        factionManager.removeFactionFromDatabase(faction);
        MineClans.getInstance().getLeaderboardManager().invalidateAfterFactionRemoval();
        redisProvider.removeFaction(faction.getId());
        return new DisbandResult(DisbandResultState.SUCCESS, faction);
    }

    public TransferResult transfer(Player player, String newOwnerName) {
        if (newOwnerName == null) {
            return new TransferResult(TransferResult.TransferResultState.NULL_NAME, null);
        }

        FactionPlayer factionPlayer = factionPlayerManager.getOrLoad(player.getUniqueId());
        Faction faction = factionPlayer == null ? null : factionPlayer.getFaction();

        if (faction == null) {
            return new TransferResult(TransferResult.TransferResultState.NO_FACTION, null);
        }

        UUID oldOwnerId = factionPlayer.getPlayerId();

        if (!oldOwnerId.equals(faction.getOwner())) {
            return new TransferResult(TransferResult.TransferResultState.NOT_OWNER, faction);
        }

        FactionPlayer newOwnerPlayer = factionPlayerManager.getOrLoad(newOwnerName);

        if (newOwnerPlayer == null || !faction.getMembers().contains(newOwnerPlayer.getPlayerId())) {
            return new TransferResult(TransferResult.TransferResultState.MEMBER_NOT_FOUND, faction);
        }

        UUID newOwnerId = newOwnerPlayer.getPlayerId();
        if (oldOwnerId.equals(newOwnerId)) {
            return new TransferResult(TransferResult.TransferResultState.SAME_OWNER, faction);
        }

        factionManager.updateFactionOwner(faction.getId(), newOwnerId);
        factionManager.saveFactionToDatabase(faction);
        redisProvider.updateFactionOwner(faction.getId(), newOwnerId);
        factionPlayerManager.updateRank(newOwnerId, Rank.LEADER);
        factionPlayerManager.save(newOwnerId);
        provider.getRanksDAO().setRank(newOwnerId, Rank.LEADER);
        redisProvider.updateRank(newOwnerId, Rank.LEADER);
        factionPlayerManager.updateRank(oldOwnerId, Rank.RECRUIT);
        factionPlayerManager.save(oldOwnerId);
        provider.getRanksDAO().setRank(oldOwnerId, Rank.RECRUIT);
        redisProvider.updateRank(oldOwnerId, Rank.RECRUIT);

        return new TransferResult(TransferResult.TransferResultState.SUCCESS, faction);
    }

    public RenameResult rename(Player player, String newName) {
        if (newName == null) {
            return new RenameResult(null, RenameResultState.NULL_NAME);
        }

        Faction faction = MineClans.getInstance().getFactionManager().getFaction(newName);
        if (faction != null) {
            return new RenameResult(null, RenameResultState.ALREADY_EXISTS);
        }

        if (!FactionNamingUtil.isValidName(newName)) {
            return new RenameResult(null, RenameResultState.INVALID_NAME);
        }

        FactionPlayer factionPlayer = factionPlayerManager
                .getOrLoad(player.getUniqueId());
        Faction playerFaction = factionPlayer == null ? null : factionPlayer.getFaction();

        if (playerFaction == null) {
            return new RenameResult(null, RenameResultState.NOT_IN_FACTION);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.LEADER)) {
            return new RenameResult(playerFaction, RenameResultState.NO_PERMISSION);
        }

        if (playerFaction.isRenameCooldown()) {
            return new RenameResult(playerFaction, RenameResultState.COOLDOWN);
        }

        if (EventDispatcher.fireCancellable(
                new FactionRenameEvent(player, playerFaction, playerFaction.getName(), newName))) {
            return new RenameResult(playerFaction, RenameResultState.CANCELLED);
        }

        try {
            if (!factionManager.updateFactionName(playerFaction.getId(), newName)) {
                return new RenameResult(playerFaction, RenameResultState.ALREADY_EXISTS);
            }
            factionManager.saveFactionToDatabase(playerFaction);
            redisProvider.updateName(playerFaction.getId(), newName);
        } catch (IllegalArgumentException ex) {
            return new RenameResult(playerFaction, RenameResultState.ERROR);
        }

        return new RenameResult(playerFaction, RenameResultState.SUCCESS);
    }

    public RenameDisplayResult renameDisplay(Player player, String displayName) {
        if (displayName != null) {
            if (!NameUtil.isValidName(displayName)) {
                return new RenameDisplayResult(null, RenameDisplayResultState.INVALID_NAME);
            }
            FactionPlayer factionPlayer = factionPlayerManager
                    .getOrLoad(player.getUniqueId());
            Faction playerFaction = factionPlayer == null ? null : factionPlayer.getFaction();
            if (playerFaction != null) {
                try {
                    if (!displayName.toLowerCase().equals(playerFaction.getName())) {
                        return new RenameDisplayResult(playerFaction, RenameDisplayResultState.DIFFERENT_NAME);
                    }
                    factionManager.updateFactionDisplayName(playerFaction.getId(), displayName);
                    factionManager.saveFactionToDatabase(playerFaction);
                    redisProvider.updateDisplayName(playerFaction.getId(), displayName);
                } catch (IllegalArgumentException ex) {
                    return new RenameDisplayResult(playerFaction, RenameDisplayResultState.ERROR);
                }
                return new RenameDisplayResult(playerFaction, RenameDisplayResultState.SUCCESS);
            } else {
                return new RenameDisplayResult(null, RenameDisplayResultState.NOT_IN_FACTION);
            }
        } else {
            return new RenameDisplayResult(null, RenameDisplayResultState.NULL_NAME);
        }
    }

    public ToggleChatResult toggleChat(Player player) {
        FactionPlayer factionPlayer = getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new ToggleChatResult(ToggleChatResult.ToggleChatState.NOT_IN_FACTION);
        }

        factionPlayer.toggleChat();
        return new ToggleChatResult(factionPlayer.getChatMode());
    }

    /**
     * Sets the chat channel for this session, for {@code /f chat <f|a|t|public>}.
     * The mode lives on the cached FactionPlayer and resets on restart.
     */
    public ToggleChatResult setChatMode(Player player, ToggleChatResult.ToggleChatState mode) {
        FactionPlayer factionPlayer = getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new ToggleChatResult(ToggleChatResult.ToggleChatState.NOT_IN_FACTION);
        }
        factionPlayer.setChatMode(mode);
        return new ToggleChatResult(factionPlayer.getChatMode());
    }

    /** Colored role symbol of the sender in chat.yml terms. Empty when the rank has none. */
    private static String roleSymbol(Faction faction, Player player) {
        return MineClans.getInstance().getChatSettings().roleSymbol(faction.getRank(player.getUniqueId()));
    }

    /** Renders a clan channel line from chat.yml. Placeholders are filled in one pass, so player text is never expanded. */
    private String renderChannel(ChatChannel channel, Player player, Faction faction, String message) {
        ChatSettings settings = MineClans.getInstance().getChatSettings();
        Map<String, String> values = new HashMap<>();
        values.put("prefix", settings.prefix(channel));
        values.put("role", roleSymbol(faction, player));
        values.put("player", player.getName());
        values.put("clan", faction.getDisplayName());
        values.put("message", message);
        return ChatFormat.render(settings.format(channel), values);
    }

    public FactionChatResult sendFactionMessage(Player player, String message) {
        FactionPlayer factionPlayer = getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new FactionChatResult(FactionChatResult.FactionChatState.NOT_IN_FACTION, message, null,
                    factionPlayer);
        }

        Faction faction = factionPlayer.getFaction();
        if (MineClans.getInstance().getLanguages().isEnabled()) {
            String role = roleSymbol(faction, player);
            factionManager.sendLocalizedChat(faction, player.getName(), role, message, false);
            redisProvider.sendLocalizedChat(faction.getId(), player.getName(), role, message, false);
            return new FactionChatResult(FactionChatResult.FactionChatState.SUCCESS, message, faction, factionPlayer);
        }
        String formattedMessage = renderChannel(ChatChannel.FACTION, player, faction, message);

        // Send faction message
        factionManager.sendFactionMessage(faction, formattedMessage);

        // Send by redis
        redisProvider.sendFactionMessage(faction.getId(), formattedMessage);

        return new FactionChatResult(FactionChatResult.FactionChatState.SUCCESS, message, faction, factionPlayer);
    }

    public FactionChatResult sendAllianceMessage(Player player, String message) {
        FactionPlayer factionPlayer = getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new FactionChatResult(FactionChatResult.FactionChatState.NOT_IN_FACTION, message, null,
                    factionPlayer);
        }

        Faction faction = factionPlayer.getFaction();
        if (MineClans.getInstance().getLanguages().isEnabled()) {
            String role = roleSymbol(faction, player);
            factionManager.sendLocalizedChat(faction, player.getName(), role, message, true);
            redisProvider.sendLocalizedChat(faction.getId(), player.getName(), role, message, true);
            return new FactionChatResult(FactionChatResult.FactionChatState.SUCCESS, message, faction, factionPlayer);
        }
        String formattedMessage = renderChannel(ChatChannel.ALLIANCE, player, faction, message);

        // Send faction message
        factionManager.sendFactionMessage(faction, formattedMessage);

        // Send alliance message
        factionManager.sendAllianceMessage(faction, formattedMessage);

        // Send by redis
        redisProvider.sendFactionMessage(faction.getId(), formattedMessage);
        redisProvider.sendAllianceMessage(faction.getId(), formattedMessage);

        return new FactionChatResult(FactionChatResult.FactionChatState.SUCCESS, message, faction, factionPlayer);
    }

    /**
     * Truce chat reaches the sender's clan and every clan in truce with it, on this server and on other servers.
     * Other servers get the sender's line through the faction route (their members of this clan), and their
     * truced clans through the truce route. Servers that predate the truce route ignore it.
     */
    public FactionChatResult sendTruceMessage(Player player, String message) {
        FactionPlayer factionPlayer = getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new FactionChatResult(FactionChatResult.FactionChatState.NOT_IN_FACTION, message, null,
                    factionPlayer);
        }

        Faction faction = factionPlayer.getFaction();
        if (MineClans.getInstance().getLanguages().isEnabled()) {
            String role = roleSymbol(faction, player);
            factionManager.sendLocalizedTruceChat(faction, player.getName(), role, message);
            redisProvider.sendLocalizedChat(faction.getId(), player.getName(), role, message, false);
            redisProvider.sendLocalizedTruceChat(faction.getId(), player.getName(), role, message);
            return new FactionChatResult(FactionChatResult.FactionChatState.SUCCESS, message, faction, factionPlayer);
        }
        String formattedMessage = renderChannel(ChatChannel.TRUCE, player, faction, message);

        factionManager.sendTruceMessage(faction, formattedMessage);
        redisProvider.sendFactionMessage(faction.getId(), formattedMessage);
        redisProvider.sendTruceMessage(faction.getId(), formattedMessage);

        return new FactionChatResult(FactionChatResult.FactionChatState.SUCCESS, message, faction, factionPlayer);
    }

    public FriendlyFireResult toggleFriendlyFire(Player player) {
        FactionPlayer factionPlayer = getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new FriendlyFireResult(FriendlyFireResult.FriendlyFireResultState.NOT_IN_FACTION);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.COLEADER)) {
            return new FriendlyFireResult(FriendlyFireResult.FriendlyFireResultState.NO_PERMISSION);
        }

        Faction faction = factionPlayer.getFaction();
        boolean friendlyFire = !faction.isFriendlyFire();
        factionManager.updateFriendlyFire(faction.getId(), friendlyFire);
        factionManager.saveFactionToDatabase(faction);

        // Send redis update
        redisProvider.updateFriendlyFire(faction.getId(), friendlyFire);

        return new FriendlyFireResult(friendlyFire ? FriendlyFireResult.FriendlyFireResultState.ENABLED
                : FriendlyFireResult.FriendlyFireResultState.DISABLED);
    }

    public SetHomeResult setHome(Player player, LocationData homeLocation) {
        FactionPlayer factionPlayer = getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new SetHomeResult(SetHomeResultState.NOT_IN_FACTION);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.COLEADER)) {
            return new SetHomeResult(SetHomeResultState.NO_PERMISSION);
        }
        Faction faction = factionPlayer.getFaction();

        if (getClaimedChunks().isChunkClaimed(homeLocation)) {
            ChunkCoordinate claim = getClaimedChunks().getChunkAt(homeLocation);
            if (claim != null && !claim.getFactionId().equals(faction.getId())) {
                return new SetHomeResult(SetHomeResultState.AT_ENEMY_CLAIM);
            }
        }

        if (EventDispatcher.fireCancellable(
                new HomeChangeEvent(player, faction, HomeChangeEvent.Action.SET, homeLocation))) {
            return new SetHomeResult(SetHomeResultState.CANCELLED);
        }

        factionManager.updateHome(faction.getId(), homeLocation);
        redisProvider.updateHome(faction.getId(), homeLocation);

        // Save changes to the faction
        factionManager.saveFactionToDatabase(faction);

        return new SetHomeResult(SetHomeResultState.SUCCESS);
    }

    public HomeResult getHome(Player player) {
        FactionPlayer factionPlayer = getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new HomeResult(HomeResultState.NOT_IN_FACTION);
        }

        LocationData homeLocation = factionPlayer.getFaction().getHome();
        if (homeLocation == null) {
            return new HomeResult(HomeResultState.NO_HOME_SET);
        }
        Faction faction = factionPlayer.getFaction();
        if (getClaimedChunks().isChunkClaimed(homeLocation)) {
            ChunkCoordinate claim = getClaimedChunks().getChunkAt(homeLocation);
            if (claim != null && !claim.getFactionId().equals(faction.getId())) {
                return new HomeResult(HomeResultState.HOME_IN_ENEMY_CLAIM);
            }
        }

        return new HomeResult(HomeResultState.SUCCESS, homeLocation);
    }

    public SetRelationResult setRelation(Player player, String otherFactionName, String relationName) {
        relationName = relationName.toUpperCase();

        RelationType relationType;
        try {
            relationType = RelationType.valueOf(relationName);
        } catch (IllegalArgumentException e) {
            return new SetRelationResult(SetRelationResult.SetRelationResultState.INVALID_RELATION_TYPE, null, null,
                    null, null);
        }

        Faction faction = getFaction(player);
        if (faction == null) {
            return new SetRelationResult(SetRelationResult.SetRelationResultState.NO_FACTION, null, null, null, null);
        }

        Faction otherFaction = getFaction(otherFactionName);
        if (otherFaction == null) {
            return new SetRelationResult(SetRelationResult.SetRelationResultState.OTHER_FACTION_NOT_FOUND, faction,
                    null, null, null);
        }

        if (faction == otherFaction) {
            return new SetRelationResult(SetRelationResult.SetRelationResultState.SAME_FACTION, faction,
                    otherFaction, null, null);
        }

        UUID factionId = faction.getId();
        UUID otherFactionId = otherFaction.getId();
        RelationType otherRelation = otherFaction.getRelationType(factionId);
        Relation currentRelation = faction.getRelation(otherFactionId);

        if (currentRelation != null && currentRelation.getRelationType() == relationType) {
            return new SetRelationResult(SetRelationResult.SetRelationResultState.ALREADY_RELATION, faction,
                    otherFaction, relationType, otherRelation);
        }

        if (EventDispatcher.fireCancellable(new RelationChangeEvent(player, faction, otherFaction,
                currentRelation == null ? null : currentRelation.getRelationType(), relationType))) {
            return new SetRelationResult(SetRelationResult.SetRelationResultState.CANCELLED, faction, otherFaction,
                    currentRelation == null ? null : currentRelation.getRelationType(), otherRelation);
        }

        factionManager.updateFactionRelation(faction.getId(), otherFactionId, relationName);
        provider.getRelationsDAO().insertOrUpdateRelation(factionId, otherFactionId, relationName);
        if (relationType == RelationType.ENEMY && MineClans.getInstance().getWebhookService() != null) {
            MineClans.getInstance().getWebhookService().clanWar(faction.getName(), otherFaction.getName(),
                    player == null ? null : player.getName());
        }

        if (relationType == RelationType.ENEMY) {
            EventDispatcher.fire(new WarDeclaredEvent(player, faction, otherFaction));
        }

        // Send update to redis
        redisProvider.updateRelation(factionId, otherFactionId, relationType);
        return new SetRelationResult(SetRelationResult.SetRelationResultState.SUCCESS, faction, otherFaction,
                relationType, otherRelation);
    }

    public RelationType getRelation(Player player, String otherFactionName) {
        // Get the player's faction
        Faction faction = getFaction(player);
        if (faction == null) {
            return RelationType.NEUTRAL; // Player is not in a faction
        }

        // Get the other faction by name
        Faction otherFaction = getFaction(otherFactionName);
        if (otherFaction == null) {
            return RelationType.NEUTRAL; // Other faction not found
        }

        // Get the relation type between the factions
        return factionManager.getEffectiveRelation(faction.getName(), otherFaction.getName());
    }

    public RankChangeResult promote(Player player, String playerName) {
        FactionPlayer target = getFactionPlayer(playerName);
        FactionPlayer sender = getFactionPlayer(player.getUniqueId());

        if (target == null || sender == null) {
            return new RankChangeResult(RankChangeResultType.PLAYER_NOT_FOUND, null);
        }

        if (!isSameFaction(sender, target)) {
            return new RankChangeResult(RankChangeResultType.NOT_IN_FACTION, null);
        }

        if (sender.getRank().isLowerThan(Rank.LEADER)) {
            return new RankChangeResult(RankChangeResultType.NO_PERMISSION, null);
        }

        if (target.getRank().isEqualOrHigherThan(sender.getRank())) {
            return new RankChangeResult(RankChangeResultType.SUPERIOR_RANK, null);
        }

        Rank nextRank = target.getRank().getNext();
        if (nextRank != null) {
            if (nextRank == Rank.LEADER) {
                return new RankChangeResult(RankChangeResultType.CANNOT_PROMOTE_TO_LEADER, null);
            }

            if (nextRank == sender.getRank()) {
                return new RankChangeResult(RankChangeResultType.CANNOT_PROMOTE, null);
            }

            UUID targetPlayerId = target.getPlayerId();

            factionPlayerManager.updateRank(targetPlayerId, nextRank);
            factionPlayerManager.save(target);
            provider.getRanksDAO().setRank(targetPlayerId, nextRank);

            // Send update to redis
            redisProvider.updateRank(targetPlayerId, nextRank);
            return new RankChangeResult(RankChangeResultType.SUCCESS, nextRank);
        }

        return new RankChangeResult(RankChangeResultType.CANNOT_PROMOTE, null);
    }

    public RankChangeResult demote(Player senderPlayer, String targetName) {
        FactionPlayer target = getFactionPlayer(targetName);
        FactionPlayer sender = getFactionPlayer(senderPlayer.getUniqueId());

        if (target == null || sender == null) {
            return new RankChangeResult(RankChangeResultType.PLAYER_NOT_FOUND, null);
        }

        if (!isSameFaction(sender, target)) {
            return new RankChangeResult(RankChangeResultType.NOT_IN_FACTION, null);
        }

        if (sender.getRank().isLowerThan(Rank.LEADER)) {
            return new RankChangeResult(RankChangeResultType.NO_PERMISSION, null);
        }

        if (target.getRank().isEqualOrHigherThan(sender.getRank())) {
            return new RankChangeResult(RankChangeResultType.SUPERIOR_RANK, null);
        }

        Rank previousRank = target.getRank().getPrevious();
        if (previousRank != null) {
            UUID targetPlayerId = target.getPlayerId();

            factionPlayerManager.updateRank(targetPlayerId, previousRank);
            factionPlayerManager.save(target);
            provider.getRanksDAO().setRank(targetPlayerId, previousRank);

            // Send update to redis
            redisProvider.updateRank(targetPlayerId, previousRank);
            return new RankChangeResult(RankChangeResultType.SUCCESS, previousRank);
        }

        return new RankChangeResult(RankChangeResultType.CANNOT_DEMOTE, null);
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
        if (factionName == null) {
            return new JoinResult(JoinResultState.NULL_NAME, null, null);
        }

        UUID playerId = player.getUniqueId();
        FactionPlayer factionPlayer = factionPlayerManager.getOrLoad(playerId);
        if (factionPlayer == null) {
            return new JoinResult(JoinResultState.NO_FACTION, null, null);
        }
        Faction faction = factionPlayer.getFaction();

        if (faction != null) {
            return new JoinResult(JoinResultState.ALREADY_HAVE_FACTION, faction, factionPlayer);
        }

        faction = factionManager.getFaction(factionName);

        if (faction != null) {
            UUID factionId = faction.getId();
            if (com.arkflame.mineclans.features.ExtrasFeature.isBanned(faction, playerId)) {
                return new JoinResult(JoinResultState.BANNED, faction, factionPlayer);
            }
            if (faction.isOpen() || provider.getInvitedDAO().isMemberInvited(factionId, playerId)) {
                MemberJoinEvent joinEvent = EventDispatcher.fire(new MemberJoinEvent(player, faction));
                if (joinEvent.isCancelled()) {
                    return new JoinResult(JoinResultState.CANCELLED, faction, factionPlayer);
                }
                if (!provider.getMemberDAO().addMemberBelowCap(factionId, playerId, faction.getMemberCap())) {
                    return new JoinResult(JoinResultState.FACTION_FULL, faction, factionPlayer);
                }
                // Update Faction
                factionPlayerManager.updateFaction(playerId, faction);
                factionPlayerManager.updateRank(playerId, Rank.RECRUIT);
                factionPlayerManager.save(factionPlayer);

                // Update Player
                factionManager.addPlayer(factionId, playerId);
                factionManager.uninvitePlayerFromFaction(factionId, playerId);
                provider.getInvitedDAO().removeInvitedMember(factionId, playerId);
                factionManager.saveFactionToDatabase(faction);

                // Update Rank/Members
                provider.getRanksDAO().setRank(playerId, Rank.RECRUIT);

                // Send update to redis
                redisProvider.updateFaction(playerId, faction.getName());
                redisProvider.updateRank(playerId, Rank.RECRUIT);
                redisProvider.addPlayer(factionId, playerId);
                redisProvider.uninvite(factionId, playerId);
                return new JoinResult(JoinResultState.SUCCESS, faction, factionPlayer);
            } else {
                return new JoinResult(JoinResultState.NOT_INVITED, faction, factionPlayer);
            }
        } else {
            return new JoinResult(JoinResultState.NO_FACTION, faction, factionPlayer);
        }
    }

    public KickResult kick(String playerName) {
        return kick(null, playerName);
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
        try {
            // Validate kicker if provided
            Faction kickerFaction = null;
            FactionPlayer kickerPlayer = null;

            if (kicker != null) {
                kickerPlayer = factionPlayerManager.getOrLoad(kicker.getUniqueId());
                if (kickerPlayer == null) {
                    return new KickResult(KickResultType.NOT_IN_FACTION, null, null);
                }

                kickerFaction = kickerPlayer.getFaction();
                if (kickerFaction == null) {
                    return new KickResult(KickResultType.NOT_IN_FACTION, null, null);
                }

                if (kickerPlayer.getRank().isLowerThan(Rank.MODERATOR)) {
                    return new KickResult(KickResultType.NOT_MODERATOR, kickerFaction, null);
                }
            }

            // Load player to kick with additional validation
            FactionPlayer kickedPlayer = factionPlayerManager.getOrLoad(playerName);
            if (kickedPlayer == null) {
                return new KickResult(KickResultType.PLAYER_NOT_FOUND, kickerFaction, null);
            }

            Faction faction = kickedPlayer.getFaction();
            if (faction == null) {
                return new KickResult(KickResultType.NO_FACTION, kickerFaction, kickedPlayer);
            }

            if (kickedPlayer.getPlayerId().equals(faction.getOwner())
                    || kickedPlayer.getRank().isEqualOrHigherThan(Rank.LEADER)) {
                return new KickResult(KickResultType.FACTION_OWNER, faction, kickedPlayer);
            }

            if (kickerFaction != null && !kickerFaction.getId().equals(faction.getId())) {
                return new KickResult(KickResultType.DIFFERENT_FACTION, kickerFaction, kickedPlayer);
            }

            if (kickerPlayer != null) {
                if (kickerPlayer.getPlayerId().equals(kickedPlayer.getPlayerId())) {
                    return new KickResult(KickResultType.NOT_YOURSELF, faction, kickedPlayer);
                }

                if (kickedPlayer.getRank().isEqualOrHigherThan(kickerPlayer.getRank())) {
                    return new KickResult(KickResultType.SUPERIOR_RANK, faction, kickedPlayer);
                }
            }

            synchronized (faction) {
                if (!faction.isMember(kickedPlayer.getPlayerId())) {
                    return new KickResult(KickResultType.ALREADY_KICKED, faction, kickedPlayer);
                }
                if (faction.getMembers().size() <= 1) {
                    return new KickResult(KickResultType.LAST_MEMBER, faction, kickedPlayer);
                }
                faction.removeMember(kickedPlayer.getPlayerId());
                kickedPlayer.setFaction(null);
            }

            // Update Redis
            redisProvider.updateFaction(kickedPlayer.getPlayerId(), null);
            redisProvider.removePlayer(faction.getId(), kickedPlayer.getPlayerId());

            // Update data stores
            factionPlayerManager.save(kickedPlayer);
            provider.getMemberDAO().removeMember(faction.getId(), kickedPlayer.getPlayerId());

            EventDispatcher.fire(new MemberLeaveEvent(kickedPlayer.getPlayer(), faction,
                    kickerPlayer != null));

            return new KickResult(KickResultType.SUCCESS, faction, kickedPlayer);
        } catch (Exception e) {
            MineClans.getInstance().getLogger().log(Level.SEVERE, "Error processing kick command", e);
            return new KickResult(KickResultType.ERROR, null, null);
        }
    }

    private boolean isSameFaction(FactionPlayer factionPlayer, FactionPlayer factionPlayer2) {
        if (factionPlayer == null || factionPlayer2 == null) {
            return false;
        }
        return isSameFaction(factionPlayer.getFaction(), factionPlayer2.getFaction());
    }

    private boolean isSameFaction(Faction faction, Faction faction2) {
        if (faction == null || faction2 == null) {
            return false;
        }
        return faction.getId().equals(faction2.getId());
    }

    public OpenChestResult openChest(Player player) {
        FactionPlayer factionPlayer = getFactionPlayer(player);
        Faction faction = factionPlayer == null ? null : factionPlayer.getFaction();
        if (faction == null) {
            return new OpenChestResult(OpenChestResultType.NOT_IN_FACTION, faction, factionPlayer);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.MEMBER)) {
            return new OpenChestResult(OpenChestResultType.NO_PERMISSION, faction, factionPlayer);
        }

        try {
            FactionChestPage.open(player, faction, 0);
            return new OpenChestResult(OpenChestResultType.SUCCESS, faction, factionPlayer);
        } catch (Exception e) {
            e.printStackTrace();
            return new OpenChestResult(OpenChestResultType.ERROR, faction, factionPlayer);
        }
    }

    public FocusResult focus(Player player, String factionName) {
        FactionPlayer factionPlayer = factionPlayerManager.getOrLoad(player.getUniqueId());
        if (factionPlayer == null) {
            return new FocusResult(FocusResultType.NOT_IN_FACTION);
        }
        Faction faction = factionPlayer.getFaction();
        if (faction == null) {
            return new FocusResult(FocusResultType.NOT_IN_FACTION);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.RECRUIT)) {
            return new FocusResult(FocusResultType.NO_PERMISSION);
        }

        Faction targetFaction = MineClans.getInstance().getFactionManager().getFaction(factionName);
        if (targetFaction == null) {
            faction.setFocusedFaction(null);
            return new FocusResult(FocusResultType.FACTION_NOT_FOUND);
        }

        if (faction == targetFaction) {
            return new FocusResult(FocusResultType.SAME_FACTION);
        }

        faction.setFocusedFaction(targetFaction.getId());
        redisProvider.focus(faction.getId(), targetFaction.getId());

        return new FocusResult(FocusResultType.SUCCESS);
    }

    public WithdrawResult withdraw(Player player, double amount) {
        if (!Double.isFinite(amount) || amount <= 0) {
            return new WithdrawResult(WithdrawResultType.INVALID_AMOUNT, 0); // Invalid amount
        }

        if (!MineClans.getInstance().isVaultHooked()) {
            return new WithdrawResult(WithdrawResultType.NO_ECONOMY, 0); // Vault not hooked
        }

        Economy economy = MineClans.getInstance().getVaultEconomy();

        FactionPlayer factionPlayer = getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new WithdrawResult(WithdrawResultType.NOT_IN_FACTION, 0); // Player is not in a faction
        }

        Faction faction = factionPlayer.getFaction();
        Rank playerRank = factionPlayer.getRank();

        // Check if player rank is above a certain rank
        if (playerRank.isLowerThan(Rank.COLEADER)) {
            return new WithdrawResult(WithdrawResultType.NO_PERMISSION, 0); // Player doesn't have sufficient permission
        }

        // Check if there's enough balance in the faction
        double factionBalance = faction.getBalance();
        if (factionBalance < amount) {
            return new WithdrawResult(WithdrawResultType.INSUFFICIENT_FUNDS, factionBalance); // Not enough balance
        }

        if (EventDispatcher.fireCancellable(
                new BankTransactionEvent(player, faction, BankTransactionEvent.Action.WITHDRAW, amount))) {
            return new WithdrawResult(WithdrawResultType.CANCELLED, 0);
        }

        // Assuming your FactionManager class has a method to withdraw currency
        boolean withdrawn = factionManager.withdraw(faction.getId(), amount);
        if (!withdrawn)
            return new WithdrawResult(WithdrawResultType.ERROR, 0);
        boolean deposited = economy.depositPlayer(player, amount).type == EconomyResponse.ResponseType.SUCCESS;
        if (!deposited) {
            factionManager.deposit(faction.getId(), amount);
            return new WithdrawResult(WithdrawResultType.ERROR, 0);
        }
        // Save to database
        factionManager.saveFactionToDatabase(faction);
        recordBankEntry(faction, player, "withdraw", amount);
        redisProvider.withdraw(faction.getId(), amount);
        return new WithdrawResult(WithdrawResultType.SUCCESS, amount); // Withdrawal successful
    }

    /** Appends one bank history row on the database thread. No-op when banklog is disabled. */
    private void recordBankEntry(Faction faction, Player player, String action, double amount) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || plugin.getConfigService() == null
                || !plugin.getConfigService().isEnabled("banklog")) {
            return;
        }
        UUID factionId = faction.getId();
        UUID playerId = player.getUniqueId();
        String playerName = player.getName();
        long now = System.currentTimeMillis();
        plugin.getDatabaseExecutor().run(() -> plugin.getDatabaseProvider().getBankLogDAO()
                .insert(factionId, playerId, playerName, action, amount, now))
                .exceptionally(error -> {
                    plugin.getLogger().log(Level.WARNING, "MineClans could not record a bank entry", error);
                    return null;
                });
    }

    public DepositResult deposit(Player player, double amount) {
        if (!Double.isFinite(amount) || amount <= 0) {
            return new DepositResult(DepositResultType.INVALID_AMOUNT, 0); // Invalid amount
        }

        if (!MineClans.getInstance().isVaultHooked()) {
            return new DepositResult(DepositResultType.NO_ECONOMY, 0); // Vault not hooked
        }

        Economy economy = MineClans.getInstance().getVaultEconomy();

        FactionPlayer factionPlayer = getFactionPlayer(player.getUniqueId());
        if (factionPlayer == null || factionPlayer.getFaction() == null) {
            return new DepositResult(DepositResultType.NOT_IN_FACTION, 0); // Player is not in a faction
        }

        Faction faction = factionPlayer.getFaction();
        Rank playerRank = factionPlayer.getRank();

        if (playerRank.isLowerThan(Rank.RECRUIT)) {
            return new DepositResult(DepositResultType.NO_PERMISSION, 0); // Player doesn't have sufficient permission
        }

        if (!economy.has(player, amount)) {
            return new DepositResult(DepositResultType.NO_MONEY, 0); // Player doesn't have sufficient permission
        }

        if (EventDispatcher.fireCancellable(
                new BankTransactionEvent(player, faction, BankTransactionEvent.Action.DEPOSIT, amount))) {
            return new DepositResult(DepositResultType.CANCELLED, 0);
        }

        // Assuming your FactionManager class has a method to deposit currency
        boolean withdrawn = economy.withdrawPlayer(player, amount).type == EconomyResponse.ResponseType.SUCCESS;
        if (!withdrawn)
            return new DepositResult(DepositResultType.ERROR, 0);
        boolean deposited = factionManager.deposit(faction.getId(), amount);
        if (!deposited) {
            economy.depositPlayer(player, amount);
            return new DepositResult(DepositResultType.ERROR, 0);
        }
        // Save to database
        factionManager.saveFactionToDatabase(faction);
        recordBankEntry(faction, player, "deposit", amount);
        redisProvider.deposit(faction.getId(), amount);
        QuestService quests = MineClans.getInstance().getQuestService();
        if (quests != null) {
            quests.addProgress(faction, "deposit-money", (int) Math.min(Integer.MAX_VALUE, Math.floor(amount)));
        }
        return new DepositResult(DepositResultType.SUCCESS, amount); // Deposit successful
    }

    public void updatePower(FactionPlayer player, double amount, boolean publishUpdate) {
        if (applyPower(player, amount, publishUpdate)) {
            Faction faction = player.getFaction();
            if (faction != null) {
                faction.updatePower();
            }
        }
    }

    public void regeneratePower(Map<FactionPlayer, Double> updates) {
        Set<Faction> changedFactions = new HashSet<>();
        for (Map.Entry<FactionPlayer, Double> entry : updates.entrySet()) {
            FactionPlayer player = entry.getKey();
            double amount = entry.getValue();
            if (player.addPower(amount)) {
                try {
                    savePower(player, amount);
                    Faction faction = player.getFaction();
                    if (faction != null) {
                        changedFactions.add(faction);
                    }
                } catch (RuntimeException error) {
                    MineClans.getInstance().getLogger().log(Level.WARNING, "Could not save regenerated power", error);
                }
            }
        }
        for (Faction faction : changedFactions) {
            faction.updatePower();
        }
    }

    private boolean applyPower(FactionPlayer player, double amount, boolean publishUpdate) {
        if (player == null || !player.addPower(amount)) {
            return false;
        }
        if (publishUpdate) {
            savePower(player, amount);
        }
        return true;
    }

    private void savePower(FactionPlayer player, double amount) {
        factionPlayerManager.save(player);
        redisProvider.updatePower(player.getPlayerId(), amount);
    }

    public void updatePower(Player player, double amount, boolean publishUpdate) {
        FactionPlayer factionPlayer = getFactionPlayer(player);
        updatePower(factionPlayer, amount, publishUpdate);
    }

    public AddKillResult addKill(Player player, Player killed) {
        FactionPlayer factionPlayer = getFactionPlayer(player);
        FactionPlayer killedPlayer = getFactionPlayer(killed);

        // Ensure both players exist in the system
        if (factionPlayer == null || killedPlayer == null) {
            return new AddKillResult(AddKillResultType.PLAYER_NOT_FOUND);
        }

        Faction faction = factionPlayer.getFaction();

        if (faction == null) {
            return new AddKillResult(AddKillResultType.NO_FACTION);
        }

        Faction killedFaction = killedPlayer.getFaction();

        // Ignore kills within the same faction
        if (isSameFaction(faction, killedFaction)) {
            return new AddKillResult(AddKillResultType.SAME_FACTION);
        }

        // Add kill to the faction player and possibly to the faction
        boolean playerKill = factionPlayer.addKill(killed.getUniqueId());
        boolean factionKill = faction.addKill(killed.getUniqueId());
        if (playerKill || factionKill) {
            if (playerKill) {
                factionPlayerManager.save(factionPlayer);
            }
            if (factionKill) {
                factionManager.saveFactionToDatabase(faction);
            }
            return new AddKillResult(AddKillResultType.SUCCESS);
        }
        return new AddKillResult(AddKillResultType.ALREADY_KILLED);
    }

    public int getKills(Player player) {
        FactionPlayer factionPlayer = getFactionPlayer(player);

        if (factionPlayer == null) {
            return 0;
        }

        return factionPlayer.getKills();
    }

    public AddEventsWonResult addEvenstsWon(Player player) {
        FactionPlayer factionPlayer = getFactionPlayer(player);

        // Ensure player exist in the system
        if (factionPlayer == null) {
            return new AddEventsWonResult(AddEventsWonResultType.PLAYER_NOT_FOUND);
        }

        Faction faction = factionPlayer.getFaction();

        if (faction == null) {
            return new AddEventsWonResult(AddEventsWonResultType.NO_FACTION);
        }

        // Add event won
        faction.addEventsWon();
        return new AddEventsWonResult(AddEventsWonResultType.SUCCESS);
    }

    public int getEventsWon(Player player) {
        FactionPlayer factionPlayer = getFactionPlayer(player);

        if (factionPlayer == null) {
            return 0;
        }

        Faction faction = factionPlayer.getFaction();

        if (faction == null) {
            return 0;
        }

        return faction.getEventsWon();
    }

    public ClanEvent getCurrentEvent() {
        return MineClans.getInstance().getClanEventScheduler().getEvent();
    }

    public DiscordResult setDiscord(Player player, String discordLink) {
        FactionPlayer factionPlayer = factionPlayerManager.getOrLoad(player.getUniqueId());
        Faction playerFaction = factionPlayer == null ? null : factionPlayer.getFaction();

        if (playerFaction == null) {
            return new DiscordResult(DiscordResult.DiscordResultState.NO_FACTION);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.LEADER)) {
            return new DiscordResult(DiscordResult.DiscordResultState.NO_PERMISSION);
        }

        // Updated Regex for a valid Discord invite link
        Pattern pattern = DISCORD_LINK_PATTERN;

        // Check if the discordLink is null, empty, or doesn't match the pattern
        if (discordLink == null || discordLink.isEmpty() || !pattern.matcher(discordLink).matches()) {
            if (playerFaction.setDiscord(null)) {
                factionManager.saveFactionToDatabase(playerFaction);
            }
            return new DiscordResult(DiscordResult.DiscordResultState.INVALID_DISCORD_LINK);
        }

        try {
            if (playerFaction.setDiscord(discordLink)) {
                factionManager.saveFactionToDatabase(playerFaction);
            }
            return new DiscordResult(DiscordResult.DiscordResultState.SUCCESS, playerFaction);
        } catch (IllegalArgumentException ex) {
            return new DiscordResult(DiscordResult.DiscordResultState.ERROR, playerFaction);
        }
    }

    public AnnouncementResult setAnnouncement(Player player, String announcement) {
        FactionPlayer factionPlayer = factionPlayerManager.getOrLoad(player.getUniqueId());
        Faction playerFaction = factionPlayer == null ? null : factionPlayer.getFaction();

        if (playerFaction == null) {
            return new AnnouncementResult(AnnouncementResult.AnnouncementResultState.NO_FACTION);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.LEADER)) {
            return new AnnouncementResult(AnnouncementResult.AnnouncementResultState.NO_PERMISSION);
        }

        // Check if the discordLink is null, empty, or doesn't match the pattern
        if (announcement == null || announcement.isEmpty()) {
            if (playerFaction.setAnnouncement(null)) {
                factionManager.saveFactionToDatabase(playerFaction);
                redisProvider.setAnnouncement(playerFaction.getId(), null);
            }
            return new AnnouncementResult(AnnouncementResult.AnnouncementResultState.NO_ANNOUNCEMENT);
        }

        try {
            if (playerFaction.setAnnouncement(announcement)) {
                factionManager.saveFactionToDatabase(playerFaction);
                redisProvider.setAnnouncement(playerFaction.getId(), announcement);
            }
            return new AnnouncementResult(AnnouncementResult.AnnouncementResultState.SUCCESS, playerFaction);
        } catch (IllegalArgumentException ex) {
            return new AnnouncementResult(AnnouncementResult.AnnouncementResultState.ERROR, playerFaction);
        }
    }

    public OpenResult toggleOpen(Player player) {
        // Retrieve the FactionPlayer instance for the given player
        FactionPlayer factionPlayer = factionPlayerManager.getOrLoad(player.getUniqueId());
        if (factionPlayer == null) {
            return new OpenResult(OpenResult.OpenResultState.NO_FACTION);
        }

        // Retrieve the Faction instance for the player's faction
        Faction faction = factionPlayer.getFaction();

        // Check if the player is part of a faction
        if (faction == null) {
            return new OpenResult(OpenResult.OpenResultState.NO_FACTION);
        }

        // Check if the player has sufficient rank to toggle the open state
        if (factionPlayer.getRank().isLowerThan(Rank.COLEADER)) {
            return new OpenResult(OpenResult.OpenResultState.NO_PERMISSION);
        }

        // Retrieve the current open state of the faction
        boolean currentlyOpen = faction.isOpen();

        // Toggle the open state
        boolean newOpenState = !currentlyOpen;
        faction.setOpen(newOpenState);

        // Save changes to the faction
        factionManager.saveFactionToDatabase(faction);

        // Return the result indicating the new state of the faction
        return new OpenResult(OpenResult.OpenResultState.SUCCESS, faction, newOpenState);
    }

    public AddDeathResult addDeath(Player player) {
        FactionPlayer factionPlayer = factionPlayerManager.getOrLoad(player.getUniqueId());

        if (factionPlayer == null) {
            return new AddDeathResult(AddDeathResult.AddDeathResultState.NO_PLAYER, factionPlayer);
        }

        try {
            factionPlayer.setDeaths(factionPlayer.getDeaths() + 1);
            com.arkflame.mineclans.services.ConfigService configs = MineClans.getInstance().getConfigService();
            double powerLoss = com.arkflame.mineclans.claims.ClaimRules.sanitizedDeathLoss(
                    configs == null ? 0D : configs.getDouble("power", "power-loss-on-death", 0D));
            if (powerLoss > 0) {
                factionPlayer.addPower(-powerLoss);
            }
            factionPlayerManager.save(factionPlayer);
            return new AddDeathResult(AddDeathResult.AddDeathResultState.SUCCESS, factionPlayer);
        } catch (Exception e) {
            return new AddDeathResult(AddDeathResult.AddDeathResultState.ERROR, factionPlayer);
        }
    }

    public boolean startChestUpdate(Faction faction) {
        synchronized (faction) {
            if (faction.isEditingChest()) return false;
            faction.setEditingChest(true);
            faction.setReceivedSubDuringUpdate(false);
        }
        try {
            redisProvider.startChestUpdate(faction);
            if (!faction.isReceivedSubDuringUpdate()) return true;
            // Another server is editing this chest: release our claim, otherwise the chest stays locked.
            faction.setEditingChest(false);
            return false;
        } catch (RuntimeException error) {
            faction.setEditingChest(false);
            throw error;
        }
    }

    public void endChestUpdate(Faction faction, int page, String data) {
        MineClans plugin = MineClans.getInstance();
        CheckedRunnable save = () -> writeChestEdit(faction, page, data);
        CompletableFuture<Void> outcome;
        try {
            // While onDisable runs, the save happens here on the calling thread (bounded by the retry policy)
            // instead of queueing behind an executor that is about to stop.
            outcome = plugin.isDisabling()
                    ? plugin.getDatabaseExecutor().runInline(save)
                    : plugin.getDatabaseExecutor().runOrInlineWhenRefused(save);
        } catch (RuntimeException error) {
            faction.setEditingChest(false);
            throw error;
        }
        outcome.whenComplete((ignored, error) -> {
            faction.setEditingChest(false);
            if (error != null) plugin.getLogger().log(java.util.logging.Level.WARNING, "MineClans chest save failed", error);
        });
    }

    /** Writes one chest page (or only releases the lock when {@code data} is null) and publishes the end of the edit. */
    private void writeChestEdit(Faction faction, int page, String data) {
        boolean saved = false;
        try {
            if (data != null) {
                RetryPolicy.run(CHEST_SAVE_ATTEMPTS, CHEST_SAVE_BACKOFF_MILLIS, CHEST_SAVE_MAX_BACKOFF_MILLIS,
                        RetryPolicy::sleep, () -> {
                            provider.getChestDAO().savePage(faction.getId(), page, data);
                            return null;
                        });
                saved = true;
            }
        } finally {
            if (saved) redisProvider.endChestUpdate(faction, page);
            else redisProvider.endChestUpdate(faction, false);
        }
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
        if (player == null || toFactionId == null) {
            return false;
        }
        FactionPlayer factionPlayer = factionPlayerManager.getIfCached(player.getUniqueId());
        Faction faction = factionPlayer == null ? null : factionPlayer.getFactionIfCached();
        return faction != null && toFactionId.equals(faction.getId());
    }

    public boolean isSameTeam(Player player, UUID toFactionId) {
        if (toFactionId == null) {
            return false;
        }
        FactionPlayer factionPlayer = factionPlayerManager.getOrLoad(player.getUniqueId());
        if (factionPlayer == null) {
            return false;
        }
        Faction faction = factionPlayer.getFaction();
        if (faction == null) {
            return false;
        }
        return toFactionId.equals(faction.getId());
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
        if (factionId == null) {
            return false;
        }
        ClaimedChunks claims = getClaimedChunks();
        if (!factionId.equals(claims.getClaimingFactionId(x, z, worldName))) {
            return false;
        }
        Faction faction = getFaction(factionId);
        if (faction != null && EventDispatcher.fireCancellable(
                new ClaimEvent(player, faction, x, z, worldName, ClaimEvent.Action.UNCLAIM))) {
            return false;
        }
        return claims.unclaimChunk(x, z, worldName, true);
    }

    public ClaimResult claimChunk(UUID claimingFaction, int x, int z, String worldName, boolean publishUpdate) {
        return claimChunk(null, claimingFaction, x, z, worldName, publishUpdate);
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
        Faction faction = getFaction(claimingFaction);
        if (faction != null && EventDispatcher.fireCancellable(
                new ClaimEvent(player, faction, x, z, worldName, ClaimEvent.Action.CLAIM))) {
            return ClaimResult.CANCELLED;
        }
        // Soft WorldGuard dependency: refuse claims that overlap a protected region.
        WorldGuardReflectionUtil worldGuard = MineClans.getInstance().getWorldGuardIntegration();
        if (worldGuard != null && worldGuard.isEnabled()
                && worldGuard.chunkOverlapsRegion(x, z, worldName)) {
            return ClaimResult.CANCELLED;
        }
        ClaimedChunks claims = getClaimedChunks();
        synchronized (claims) {
            ClaimResult claimResult = canBeClaimed(claimingFaction, x, z, worldName);
            if (claimResult.isSuccess()) {
                claims.claimChunk(claimingFaction, x, z, worldName, publishUpdate);
            }
            return claimResult;
        }
    }

    public ClaimResult canBeClaimed(UUID claimingFactionId, int x, int z, String worldName) {
        // 1. Check if claiming faction exists
        Faction claimingFaction = getFaction(claimingFactionId);
        if (claimingFaction == null) {
            return ClaimResult.FACTION_NOT_FOUND;
        }

        // 2. Check claim limits
        int currentClaims = claimingFaction.getClaimedLandCount();
        int maxClaims = claimingFaction.getClaimLimit();
        if (currentClaims >= maxClaims) {
            return ClaimResult.CLAIM_LIMIT_REACHED;
        }

        // 3. Check if original faction still exists
        ClaimedChunks claims = getClaimedChunks();
        UUID chunkFactionId = claims.getClaimingFactionId(x, z, worldName);
        if (chunkFactionId == null) {
            return ClaimResult.SUCCESS;
        }
        Faction chunkFaction = getFaction(chunkFactionId);
        if (chunkFaction == null) {
            return ClaimResult.CHUNK_FACTION_GONE;
        }

        // 4. Check if chunk is already claimed
        if (claimingFactionId.equals(chunkFactionId)) {
            return ClaimResult.ALREADY_CLAIMED;
        }

        // 5. Check adjacent claims for raiding
        boolean hasAdjacentClaim = false;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0)
                    continue;

                ChunkCoordinate adjacent = claims.getChunkAt(x + dx, z + dz, worldName);
                if (adjacent != null && claimingFactionId.equals(adjacent.getFactionId())) {
                    hasAdjacentClaim = true; // Has adjacent claim from claiming faction
                    break;
                }
            }
        }

        if (!hasAdjacentClaim) {
            return ClaimResult.NO_ADJACENT_CLAIM;
        }

        // 6. Check if enemy chunk is raidable
        if (!chunkFaction.canBeRaided()) {
            return ClaimResult.NOT_RAIDABLE;
        }

        return ClaimResult.SUCCESS;
    }

    public String getFactionDisplayName(UUID factionId) {
        if (factionId == null) {
            return "";
        }
        Faction faction = getFaction(factionId);
        if (faction == null) {
            return "";
        }
        return faction.getDisplayName();
    }

    public String getFactionDisplayName(Player target) {
        if (target == null) {
            return "";
        }
        Faction faction = getFaction(target);
        if (faction == null) {
            return "";
        }
        return faction.getDisplayName();
    }

    public String getRankStars(UUID uniqueId) {
        if (uniqueId == null) {
            return "";
        }
        FactionPlayer factionPlayer = getFactionPlayer(uniqueId);
        if (factionPlayer == null) {
            return "";
        }
        return factionPlayer.getRank().getStars();
    }

    public String getRelationColor(Player viewer, Player target) {
        if (viewer == null || target == null) {
            return RelationType.NEUTRAL.getColor().toString();
        }
        Faction viewerFaction = getFaction(viewer);
        Faction targetFaction = getFaction(target);
        if (viewerFaction == null || targetFaction == null) {
            return RelationType.NEUTRAL.getColor().toString();
        }
        RelationType relation = factionManager.getEffectiveRelation(viewerFaction.getName(), targetFaction.getName());
        com.arkflame.mineclans.services.RelationsService service =
                MineClans.getInstance().getRelationsService();
        if (service != null) {
            return service.chatColor(relation);
        }
        ChatColor color = relation.getColor();
        if (color == null) {
            return RelationType.NEUTRAL.getColor().toString();
        }
        return color.toString();
    }

    public boolean isFocusedFaction(Player viewer, Player target) {
        Faction viewerFaction = getFaction(viewer);
        Faction targetFaction = getFaction(target);
        if (viewerFaction == null || targetFaction == null) {
            return false;
        }
        return viewerFaction.isFocusedFaction(targetFaction.getId());
    }

    public RallyResult rally(Player player) {
        Faction faction = getFaction(player);
        if (faction == null) {
            return new RallyResult(RallyResultType.NO_FACTION);
        }
        UUID playerId = player.getUniqueId();
        if (faction.getRank(playerId).isLowerThan(Rank.RECRUIT)) {
            return new RallyResult(RallyResultType.NO_RANK);
        }
        if (faction.hasRallyCooldown()) {
            return new RallyResult(RallyResultType.IN_COOLDOWN);
        }
        faction.setRally(player.getLocation());
        faction.sendLocalizedMessage("factions.rally.success",
                "%player%", player.getName(),
                "%x%", player.getLocation().getBlockX(),
                "%z%", player.getLocation().getBlockZ());
        return new RallyResult(RallyResultType.SUCCESS);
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
