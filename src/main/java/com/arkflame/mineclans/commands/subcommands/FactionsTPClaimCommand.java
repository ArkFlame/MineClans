package com.arkflame.mineclans.commands.subcommands;

import java.util.List;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.MineClansAPI;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.utils.LocationData;

public class FactionsTPClaimCommand {
    private static final String BASE_PATH = "factions.tpclaim.";

    public static void onCommand(Player player, ModernArguments args) {
        MineClans mineClans = MineClans.getInstance();
        MineClansAPI api = mineClans.getAPI();
        ConfigWrapper messages = mineClans.getMessages(player);

        Faction faction = api.getFaction(player);
        if (faction == null) {
            send(player, messages, "not_in_faction");
            return;
        }

        List<ChunkCoordinate> claims = FactionsClaimsCommand.orderedClaims(
                api.getClaimedChunks().getClaimedChunks(faction.getId()));
        if (claims == null || claims.isEmpty()) {
            send(player, messages, "no_claims");
            return;
        }

        final int claimIndex = args.getNumber(1);
        if (!isValidClaimIndex(claimIndex, claims.size())) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "invalid_claim_number")
                    .replace("{max}", String.valueOf(claims.size()))));
            return;
        }

        final ChunkCoordinate targetClaim = claims.get(claimIndex);
        final String worldName = targetClaim.getWorldName();
        String serverName = MineClans.getServerId();
        if (!isOnThisServer(targetClaim.getServerName(), serverName)) {
            player.sendMessage(ChatColors.color(messages.getText(BASE_PATH + "other_server")));
            return;
        }

        if (worldName == null || mineClans.getServer().getWorld(worldName) == null) {
            send(player, messages, "invalid_world");
            return;
        }

        int targetChunkX = targetClaim.getX();
        int targetChunkZ = targetClaim.getZ();
        if (!faction.getId().equals(api.getClaimedChunks().getClaimingFactionId(
                targetChunkX, targetChunkZ, worldName, serverName))) {
            send(player, messages, "enemy_claim");
            return;
        }

        org.bukkit.World targetWorld = org.bukkit.Bukkit.getWorld(worldName);
        if (targetWorld == null || MineClans.scheduler() == null) {
            send(player, messages, "invalid_world");
            return;
        }
        MineClans.scheduler().runTaskForRegion(targetWorld, targetChunkX, targetChunkZ,
                () -> resolveTargetInRegion(player, mineClans, messages, claimIndex, worldName,
                        targetChunkX, targetChunkZ));
    }

    /** Runs in the claim's region: finds a safe spot above the chunk centre, then hands off to the player's region. */
    private static void resolveTargetInRegion(Player player, MineClans mineClans, ConfigWrapper messages,
            int claimIndex, String worldName, int targetChunkX, int targetChunkZ) {
        org.bukkit.World world = mineClans.getServer().getWorld(worldName);
        if (world == null) {
            return;
        }
        world.getChunkAt(targetChunkX, targetChunkZ);
        int safeY = safeSpawnY(world.getHighestBlockYAt(blockCentre(targetChunkX), blockCentre(targetChunkZ)));
        final Location targetLocation = new Location(world, blockCentre(targetChunkX), safeY,
                blockCentre(targetChunkZ));

        // The chunk data above must be read in the target region, but the player
        // and the teleport warmup belong to the player's region.
        MineClans.runForEntity(player, () -> scheduleTeleport(player, mineClans, messages, claimIndex,
                targetChunkX, targetChunkZ, targetLocation));
    }

    private static void scheduleTeleport(Player player, MineClans mineClans, ConfigWrapper messages,
            int claimIndex, int targetChunkX, int targetChunkZ, Location targetLocation) {
        if (!player.isOnline()) {
            return;
        }
        int warmup = mineClans.getCfg().getInt("claims.warmup", 10);
        ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "teleporting")
                .replace("{time}", String.valueOf(warmup))
                .replace("{claim}", String.valueOf(claimIndex))
                .replace("{x}", String.valueOf(targetChunkX))
                .replace("{z}", String.valueOf(targetChunkZ))));

        mineClans.getTeleportScheduler().schedule(player, new LocationData(targetLocation, null), warmup);
    }

    /** A claim index is valid when it selects one of the listed claims. */
    static boolean isValidClaimIndex(int index, int claimCount) {
        return index >= 0 && index < claimCount;
    }

    /** The claim must be recorded on the server this plugin instance runs on. */
    static boolean isOnThisServer(String claimServer, String serverName) {
        return claimServer.equals(serverName);
    }

    /** Block coordinate of the middle of a chunk along one axis. */
    static int blockCentre(int chunk) {
        return chunk * 16 + 8;
    }

    /** Teleport height: one block above the highest block at the chunk centre. */
    static int safeSpawnY(int highestY) {
        return highestY + 1;
    }

    private static void send(Player player, ConfigWrapper messages, String key) {
        ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + key)));
    }

    public static void showHelp(Player player) {
        MineClans mineClans = MineClans.getInstance();
        ConfigWrapper messages = mineClans.getMessages(player);

        ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "help.title")));
        ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "help.usage")));
        ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "help.description")));
    }
}
