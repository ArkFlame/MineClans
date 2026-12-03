package com.arkflame.mineclans.commands.subcommands;

import java.util.UUID;

import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.MineClansAPI;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.utils.ChatColors;


public class FactionsUnclaimCommand {
    private static final String BASE_PATH = "factions.unclaim.";

    public static void onCommand(Player player, ModernArguments args) {
        MineClans mineClans = MineClans.getInstance();
        MineClansAPI api = mineClans.getAPI();
        ConfigWrapper messages = mineClans.getMessages(player);

        if (!mineClans.getCfg().getBoolean("claims.enabled", true)) {
            send(player, messages, "disabled");
            return;
        }

        boolean all = args.hasArg(1) && args.getText(1).equalsIgnoreCase("all");
        if (isAdminForceUnclaim(all, player.hasPermission("mineclans.admin"))) {
            forceUnclaimCurrentChunk(player, api, messages);
            return;
        }

        Faction faction = api.getFaction(player);
        if (faction == null) {
            send(player, messages, "not_in_faction");
            return;
        }

        FactionPlayer factionPlayer = api.getFactionPlayer(player);
        if (factionPlayer == null || !isCoLeaderOrHigher(factionPlayer.getRank())
                || !com.arkflame.mineclans.services.RoleGate.allowed(player, "unclaim")) {
            send(player, messages, "no_permission");
            return;
        }

        if (all) {
            unclaimEverything(player, api, mineClans, messages, faction.getId());
            return;
        }
        unclaimOwnChunk(player, api, mineClans, messages, faction);
    }

    /** Administrators without the "all" argument unclaim whatever chunk they stand in. */
    static boolean isAdminForceUnclaim(boolean all, boolean isAdmin) {
        return !all && isAdmin;
    }

    /** Co-leader rank or higher is needed to unclaim. */
    static boolean isCoLeaderOrHigher(Rank rank) {
        return rank.isEqualOrHigherThan(Rank.COLEADER);
    }

    /** Name shown when the owning clan is not in the cache; {@code unknownLabel} is the viewer's localized text. */
    static String claimOwnerName(Faction owner, String unknownLabel) {
        return owner != null ? owner.getName() : unknownLabel;
    }

    /** True when a claim exists and belongs to a clan other than the given one. */
    static boolean claimedByAnotherClan(ChunkCoordinate claim, UUID factionId) {
        return claim != null && !factionId.equals(claim.getFactionId());
    }

    private static void send(Player player, ConfigWrapper messages, String key) {
        ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + key)));
    }

    private static void forceUnclaimCurrentChunk(Player player, MineClansAPI api, ConfigWrapper messages) {
        int chunkX = player.getLocation().getBlockX() >> 4;
        int chunkZ = player.getLocation().getBlockZ() >> 4;
        String worldName = player.getLocation().getWorld().getName();
        MineClans.runDatabaseThenForEntity(player,
                () -> api.getClaimedChunks().unclaimChunk(chunkX, chunkZ, worldName, true),
                removed -> ChatColors.sendMessage(player, ChatColors.color(messages.getText(
                        BASE_PATH + (removed ? "admin_forced" : "not_claimed")))));
    }

    private static void unclaimEverything(Player player, MineClansAPI api, MineClans mineClans,
            ConfigWrapper messages, UUID factionId) {
        MineClans.runDatabaseThenForEntity(player,
                () -> {
                    api.getClaimedChunks().unclaimAllChunks(factionId);
                    return null;
                },
                ignored -> {
                    ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "unclaimed_all")));
                    mineClans.getSounds().playUnclaim(player);
                });
    }

    private static void unclaimOwnChunk(Player player, MineClansAPI api, MineClans mineClans,
            ConfigWrapper messages, Faction faction) {
        int chunkX = player.getLocation().getBlockX() >> 4;
        int chunkZ = player.getLocation().getBlockZ() >> 4;
        String worldName = player.getLocation().getWorld().getName();

        if (!api.getClaimedChunks().isChunkClaimed(chunkX, chunkZ, worldName)) {
            send(player, messages, "not_claimed");
            return;
        }

        ChunkCoordinate claim = api.getClaimedChunks().getChunkAt(chunkX, chunkZ, worldName);
        if (claimedByAnotherClan(claim, faction.getId())) {
            Faction owner = mineClans.getFactionManager().getFactionIfCached(claim.getFactionId());
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "claimed_by_other")
                    .replace("%faction%", claimOwnerName(owner, messages.getText("factions.unknown_clan")))));
            return;
        }

        MineClans.runDatabaseThenForEntity(player,
                () -> api.unclaimChunk(player, faction.getId(), chunkX, chunkZ, worldName),
                success -> reportUnclaimResult(player, mineClans, messages, success, chunkX, chunkZ));
    }

    private static void reportUnclaimResult(Player player, MineClans mineClans, ConfigWrapper messages,
            boolean success, int chunkX, int chunkZ) {
        ChatColors.sendMessage(player, ChatColors.color(success
                ? messages.getText(BASE_PATH + "success")
                        .replace("%x%", String.valueOf(chunkX))
                        .replace("%z%", String.valueOf(chunkZ))
                : messages.getText(BASE_PATH + "error")));
        if (success) {
            mineClans.getSounds().playUnclaim(player);
        } else {
            mineClans.getSounds().playUpgradeFail(player);
        }
    }
}
