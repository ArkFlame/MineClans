package com.arkflame.mineclans.providers.redis;

import java.util.Arrays;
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
    private final FactionManager factionManager;
    private final FactionPlayerManager factionPlayerManager;
    private final String channelName;
    private final String instanceId;
    private final Logger logger;
    
    public FactionMessageSub(FactionManager factionManager, FactionPlayerManager factionPlayerManager, String channelName, String instanceId, Logger logger) {
        this.factionManager = factionManager;
        this.factionPlayerManager = factionPlayerManager;
        this.channelName = channelName;
        this.instanceId = instanceId;
        this.logger = logger;
    }

    @Override
    public void onMessage(String channel, String message) {
        if (channel.equals(channelName)) {
            String instanceId = message.substring(0, message.indexOf(":"));
            if (instanceId.equals(this.instanceId)) {
                return;
            }
            processMessage(message.substring(instanceId.length() + 1));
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
        if (parts[0].equalsIgnoreCase("createFaction")) {
            UUID playerId = parseUUID(parts[2]);
            String factionName = parts[3];
            factionManager.createFaction(playerId, factionName, factionId);
            return;
        } else if (parts[0].equalsIgnoreCase("updateChunk")) {
            int x = Integer.parseInt(parts[2]);
            int z = Integer.parseInt(parts[3]);
            String serverId = parts[4];
            String worldName = parts[5];
            boolean remove = Boolean.parseBoolean(parts[6]);
            factionManager.updateChunk(factionId, x, z, worldName, serverId, remove);
            return;
        }
        if (parts[0].equalsIgnoreCase("refreshClaimFlags")) {
            MineClans.getInstance().getClaimFlags().refresh(factionId);
            return;
        }
        Faction faction = factionManager.getFaction(factionId);
        if (faction == null)
            return;

        switch (parts[0]) {
            case "deposit":
                factionManager.deposit(factionId, parseDouble(parts[2]));
                break;
            case "withdraw":
                factionManager.withdraw(factionId, parseDouble(parts[2]));
                break;
            case "updateHome":
                factionManager.updateHome(factionId, LocationUtil.parseLocationData(parts[2]));
                break;
            case "updateFriendlyFire":
                factionManager.updateFriendlyFire(factionId, Boolean.parseBoolean(parts[2]));
                break;
            case "invite":
                factionManager.invitePlayerToFaction(factionId, parseUUID(parts[2]),
                        parts.length > 3 ? Long.parseLong(parts[3]) : 0);
                break;
            case "uninvite":
                factionManager.uninvitePlayerFromFaction(factionId, parseUUID(parts[2]));
                break;
            case "focus":
                faction.setFocusedFaction(parseUUID(parts[2]));
                break;
            case "announcement":
                faction.setAnnouncement(parts.length > 2 ? parts[2] : null);
                break;
            case "removePlayer":
                factionManager.removePlayer(factionId, parseUUID(parts[2]));
                break;
            case "addPlayer":
                factionManager.addPlayer(factionId, parseUUID(parts[2]));
                break;
            case "startChestUpdate":
                faction.setEditingChest(true);
                faction.setReceivedSubDuringUpdate(true);
                break;
            case "upgradeLevels":
                MineClans.getInstance().getDatabaseExecutor().run(() -> faction.mergeUpgradeLevels(
                        MineClans.getInstance().getDatabaseProvider().getUpgradeDAO().load(faction.getId())));
                break;
            case "endChestUpdate":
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
                break;
            case "updateRelation":
                UUID otherFactionId = parseUUID(parts[2]);
                String relationName = parts[3];
                factionManager.updateFactionRelation(factionId, otherFactionId, relationName);
                break;
            case "updateDisplayName":
                String displayName = parts[2];
                factionManager.updateFactionDisplayName(factionId, displayName);
                break;
            case "updateName":
                String name = parts[2];
                factionManager.updateFactionDisplayName(factionId, name);
                break;
            case "updateFactionOwner":
                UUID newOwnerId = parseUUID(parts[2]);
                factionManager.updateFactionOwner(factionId, newOwnerId);
                break;
            case "removeFaction":
                factionManager.removeFactionFromCache(faction);
                MineClans.getInstance().getLeaderboardManager().invalidateAfterFactionRemoval();
                break;
            case "sendFactionMessage":
                // Older servers send the text unencoded; rejoin it so colons in the chat line survive.
                factionManager.sendFactionMessage(faction, RedisChatCodec.joinFrom(parts, 2));
                break;
            case "sendAllianceMessage":
                factionManager.sendAllianceMessage(faction, RedisChatCodec.joinFrom(parts, 2));
                break;
            case RedisChatCodec.ACTION_LOCALIZED:
                // sender, alliance, body, role (role is absent from servers that predate it)
                if (parts.length >= 4) {
                    String body = decodeBody(parts.length > 4 ? parts[4] : "");
                    String role = decodeBody(parts.length > 5 ? parts[5] : "");
                    if (body != null && role != null) {
                        factionManager.sendLocalizedChat(faction, parts[2], role, body,
                                Boolean.parseBoolean(parts[3]));
                    }
                }
                break;
            case RedisChatCodec.ACTION_TRUCE:
                if (parts.length >= 3) {
                    String body = decodeBody(parts[2]);
                    if (body != null) {
                        factionManager.sendTruceToRelatedFactions(faction, body);
                    }
                }
                break;
            case RedisChatCodec.ACTION_LOCALIZED_TRUCE:
                // sender, body, role
                if (parts.length >= 4) {
                    String body = decodeBody(parts[3]);
                    String role = decodeBody(parts.length > 4 ? parts[4] : "");
                    if (body != null && role != null) {
                        factionManager.sendLocalizedTruceToRelatedFactions(faction, parts[2], role, body);
                    }
                }
                break;
            case "activateBuff":
                String playerName = parts[2];
                String buffName = parts[3];
                Buff buff = MineClans.getInstance().getBuffManager().getBuff(buffName);
                if (buff != null) {
                    buff.giveEffects(faction);
                    buff.notify(playerName, faction);
                }
                break;
            default:
                logger.warning("Unsupported clan action: " + parts[0]);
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
