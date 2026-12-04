package com.arkflame.mineclans.providers.redis;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.HomeResult;
import com.arkflame.mineclans.buff.Buff;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.managers.FactionPlayerManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.utils.Players;
import com.arkflame.mineclans.utils.LocationData;
import com.arkflame.mineclans.utils.LocationUtil;

import redis.clients.jedis.JedisPubSub;

public class FactionMessageSub extends JedisPubSub {
    /**
     * One faction update type. {@code parts} is the update with the action name at index 0 and the faction id at
     * index 1, exactly as received. The faction is already loaded and never null when an action runs.
     */
    @FunctionalInterface
    private interface FactionAction {
        void apply(Faction faction, UUID factionId, String[] parts);
    }

    private final FactionManager factionManager;
    private final FactionPlayerManager factionPlayerManager;
    private final String channelName;
    private final String instanceId;
    private final Logger logger;
    /** Updates that need a loaded faction, keyed by the exact action name. */
    private final Map<String, FactionAction> factionActions = new HashMap<>();

    public FactionMessageSub(FactionManager factionManager, FactionPlayerManager factionPlayerManager, String channelName, String instanceId, Logger logger) {
        this.factionManager = factionManager;
        this.factionPlayerManager = factionPlayerManager;
        this.channelName = channelName;
        this.instanceId = instanceId;
        this.logger = logger;
        registerFactionActions();
    }

    @Override
    public void onMessage(String channel, String message) {
        if (channel.equals(channelName)) {
            int separator = message.indexOf(':');
            if (separator < 0) {
                logger.warning("MineClans ignored a Redis message without a sender: " + message);
                return;
            }
            String instanceId = message.substring(0, separator);
            if (instanceId.equals(this.instanceId)) {
                return;
            }
            // Jedis drops the whole subscription when onMessage throws, so one malformed packet (or a handler
            // failure) would cut updates from every server until the reconnect. Contain it to this message.
            try {
                processMessage(message.substring(separator + 1));
            } catch (RuntimeException error) {
                logger.log(Level.WARNING, "MineClans ignored a malformed or failed Redis update", error);
            }
        }
    }

    private void processMessage(String message) {
        String[] parts = message.split(":");
        String action = parts[0];
        if (parts.length < 2)
            return;
        parts = Arrays.copyOfRange(parts, 1, parts.length);

        switch (action) {
            case "faction":
                processFactionUpdate(parts);
                break;
            case "player":
                processPlayerUpdate(parts);
                break;
            default:
                logger.warning("Unknown message type: " + parts[0]);
        }
    }

    private void processFactionUpdate(String[] parts) {
        UUID factionId = parseUUID(parts[1]);
        // These updates create or refresh state and do not need the faction to be loaded first.
        if (parts[0].equalsIgnoreCase("createFaction")) {
            createFaction(factionId, parts);
            return;
        }
        if (parts[0].equalsIgnoreCase("updateChunk")) {
            updateChunk(factionId, parts);
            return;
        }
        if (parts[0].equalsIgnoreCase("refreshClaimFlags")) {
            MineClans.getInstance().getClaimFlags().refresh(factionId);
            return;
        }
        Faction faction = factionManager.getFaction(factionId);
        if (faction == null)
            return;
        FactionAction action = factionActions.get(parts[0]);
        if (action == null) {
            logger.warning("Unsupported clan action: " + parts[0]);
            return;
        }
        action.apply(faction, factionId, parts);
    }

    private void registerFactionActions() {
        factionActions.put("deposit", (faction, factionId, parts) ->
                factionManager.deposit(factionId, parseDouble(parts[2])));
        factionActions.put("withdraw", (faction, factionId, parts) ->
                factionManager.withdraw(factionId, parseDouble(parts[2])));
        factionActions.put("updateHome", (faction, factionId, parts) ->
                factionManager.updateHome(factionId, LocationUtil.parseLocationData(parts[2])));
        factionActions.put("updateFriendlyFire", (faction, factionId, parts) ->
                factionManager.updateFriendlyFire(factionId, Boolean.parseBoolean(parts[2])));
        factionActions.put("invite", (faction, factionId, parts) ->
                factionManager.invitePlayerToFaction(factionId, parseUUID(parts[2]),
                        parts.length > 3 ? Long.parseLong(parts[3]) : 0));
        factionActions.put("uninvite", (faction, factionId, parts) ->
                factionManager.uninvitePlayerFromFaction(factionId, parseUUID(parts[2])));
        factionActions.put("focus", (faction, factionId, parts) ->
                faction.setFocusedFaction(parseUUID(parts[2])));
        factionActions.put("announcement", (faction, factionId, parts) ->
                faction.setAnnouncement(parts.length > 2 ? parts[2] : null));
        factionActions.put("removePlayer", (faction, factionId, parts) ->
                factionManager.removePlayer(factionId, parseUUID(parts[2])));
        factionActions.put("addPlayer", (faction, factionId, parts) ->
                factionManager.addPlayer(factionId, parseUUID(parts[2])));
        factionActions.put("startChestUpdate", (faction, factionId, parts) -> {
                faction.setEditingChest(true);
                faction.setReceivedSubDuringUpdate(true);
        });
        factionActions.put("upgradeLevels", (faction, factionId, parts) ->
                MineClans.getInstance().getDatabaseExecutor().run(() -> faction.mergeUpgradeLevels(
                        MineClans.getInstance().getDatabaseProvider().getUpgradeDAO().load(faction.getId()))));
        factionActions.put("endChestUpdate", this::endChestUpdate);
        factionActions.put("updateRelation", (faction, factionId, parts) ->
                factionManager.updateFactionRelation(factionId, parseUUID(parts[2]), parts[3]));
        factionActions.put("updateDisplayName", (faction, factionId, parts) ->
                factionManager.updateFactionDisplayName(factionId, parts[2]));
        factionActions.put("updateName", (faction, factionId, parts) ->
                factionManager.updateFactionDisplayName(factionId, parts[2]));
        factionActions.put("updateFactionOwner", (faction, factionId, parts) ->
                factionManager.updateFactionOwner(factionId, parseUUID(parts[2])));
        factionActions.put("removeFaction", (faction, factionId, parts) -> {
                factionManager.removeFactionFromCache(faction);
                MineClans.getInstance().getLeaderboardManager().invalidateAfterFactionRemoval();
        });
        // Older servers send the text unencoded; rejoin it so colons in the chat line survive.
        factionActions.put("sendFactionMessage", (faction, factionId, parts) ->
                factionManager.sendFactionMessage(faction, RedisChatCodec.joinFrom(parts, 2)));
        factionActions.put("sendAllianceMessage", (faction, factionId, parts) ->
                factionManager.sendAllianceMessage(faction, RedisChatCodec.joinFrom(parts, 2)));
        factionActions.put(RedisChatCodec.ACTION_LOCALIZED, this::localizedChat);
        factionActions.put(RedisChatCodec.ACTION_TRUCE, this::truceChat);
        factionActions.put(RedisChatCodec.ACTION_LOCALIZED_TRUCE, this::localizedTruceChat);
        factionActions.put("activateBuff", this::activateBuff);
    }

    /** Creates the faction locally when another server has created it. */
    private void createFaction(UUID factionId, String[] parts) {
        UUID playerId = parseUUID(parts[2]);
        String factionName = parts[3];
        factionManager.createFaction(playerId, factionName, factionId);
    }

    private void updateChunk(UUID factionId, String[] parts) {
        int x = Integer.parseInt(parts[2]);
        int z = Integer.parseInt(parts[3]);
        String serverId = parts[4];
        String worldName = parts[5];
        boolean remove = Boolean.parseBoolean(parts[6]);
        factionManager.updateChunk(factionId, x, z, worldName, serverId, remove);
    }

    /** Fields: optional flag for whether the chest page changed, then the page index. */
    private void endChestUpdate(Faction faction, UUID factionId, String[] parts) {
        MineClans.getInstance().getDatabaseExecutor().run(() -> {
            try {
                boolean updateChest = parts.length > 2 ? parts[2].equals("true") : false;
                if (updateChest) {
                    int page = parts.length > 3 ? Integer.parseInt(parts[3]) : 0;
                    faction.setChestPage(page, MineClans.getInstance().getDatabaseProvider()
                            .getChestDAO().loadPages(faction.getId()).get(page));
                }
            } finally {
                faction.setEditingChest(false);
            }
        });
    }

    /** Fields: sender, alliance flag, Base64 body, and the role (absent from servers that predate it). */
    private void localizedChat(Faction faction, UUID factionId, String[] parts) {
        if (parts.length < 4) {
            return;
        }
        String body = decodeBody(parts.length > 4 ? parts[4] : "");
        String role = decodeBody(parts.length > 5 ? parts[5] : "");
        if (body != null && role != null) {
            factionManager.sendLocalizedChat(faction, parts[2], role, body, Boolean.parseBoolean(parts[3]));
        }
    }

    /** Fields: Base64 body. */
    private void truceChat(Faction faction, UUID factionId, String[] parts) {
        if (parts.length < 3) {
            return;
        }
        String body = decodeBody(parts[2]);
        if (body != null) {
            factionManager.sendTruceToRelatedFactions(faction, body);
        }
    }

    /** Fields: sender, Base64 body, role. */
    private void localizedTruceChat(Faction faction, UUID factionId, String[] parts) {
        if (parts.length < 4) {
            return;
        }
        String body = decodeBody(parts[3]);
        String role = decodeBody(parts.length > 4 ? parts[4] : "");
        if (body != null && role != null) {
            factionManager.sendLocalizedTruceToRelatedFactions(faction, parts[2], role, body);
        }
    }

    /** Fields: player name, buff name. */
    private void activateBuff(Faction faction, UUID factionId, String[] parts) {
        String playerName = parts[2];
        String buffName = parts[3];
        Buff buff = MineClans.getInstance().getBuffManager().getBuff(buffName);
        if (buff != null) {
            buff.giveEffects(faction);
            buff.notify(playerName, faction);
        }
    }

    private void processPlayerUpdate(String[] parts) {
        UUID playerId = parseUUID(parts[1]);
        FactionPlayer player = factionPlayerManager.getOrLoad(playerId);
        if (player == null)
            return;

        switch (parts[0]) {
            case "updatePower":
                MineClans.getInstance().getAPI().updatePower(player, parseDouble(parts[2]), false);
                break;
            case "updateFaction":
                factionPlayerManager.updateFaction(playerId, factionManager.getFaction(parts[2]));
                break;
            case "updateRank":
                factionPlayerManager.updateRank(playerId, Rank.valueOf(parts[2]));
                break;
            case "requestHome":
                Player bukkitPlayer = player.isOnline() ? player.getPlayer() : null;
                if (bukkitPlayer != null) {
                    HomeResult homeResult = MineClans.getInstance().getAPI().getHome(bukkitPlayer);
                    LocationData homeLocation = homeResult.getHomeLocation();
                    if (homeLocation != null) {
                        MineClans.runForEntity(bukkitPlayer, () -> {
                            if (bukkitPlayer.isOnline()) {
                                Players.teleport(bukkitPlayer, homeLocation.getLocation());
                            }
                        });
                    }
                } else {
                    player.requestHome();
                }
                break;
            default:
                logger.warning("Unsupported player action: " + parts[0]);
                break;
        }
    }

    /** Decodes a Base64 chat body, or returns null and logs when the field is malformed. */
    private String decodeBody(String encoded) {
        try {
            return RedisChatCodec.decodeBody(encoded);
        } catch (IllegalArgumentException exception) {
            logger.warning("Ignoring malformed clan chat");
            return null;
        }
    }

    private double parseDouble(String value) {
        try {
            return Double.parseDouble(value);
        } catch (NumberFormatException e) {
            logger.log(Level.WARNING, "Failed to parse double: " + value, e);
            return 0;
        }
    }

    private UUID parseUUID(String value) {
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException e) {
            logger.log(Level.WARNING, "Failed to parse UUID: " + value, e);
            return null;
        }
    }
}
