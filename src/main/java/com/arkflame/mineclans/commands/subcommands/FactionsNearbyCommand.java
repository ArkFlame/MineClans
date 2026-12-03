package com.arkflame.mineclans.commands.subcommands;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.commands.subcommands.NearbyFormat.Entry;
import com.arkflame.mineclans.commands.subcommands.NearbyFormat.Group;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.utils.ChatColors;

public class FactionsNearbyCommand {
    private static final String BASE_PATH = "factions.nearby.";
    private static final String VANISH_PERMISSION = "mineclans.vanish";
    private static final int DEFAULT_RADIUS_CHUNKS = 1;

    public static void onCommand(Player player, ModernArguments args) {
        MineClans mineClans = MineClans.getInstance();
        ConfigWrapper messages = mineClans.getMessages(player);
        FactionPlayer factionPlayer = mineClans.getFactionPlayerManager().getOrLoad(player.getUniqueId());
        if (factionPlayer == null) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "error")));
            return;
        }
        Faction playerFaction = factionPlayer.getFaction();
        int radius = NearbyFormat.parseRadius(args.hasArg(1) ? args.getText(1) : null, DEFAULT_RADIUS_CHUNKS);

        List<Entry> entries = collectNearby(mineClans, messages, player, playerFaction, radius);
        List<Group> groups = NearbyFormat.group(entries);
        if (groups.isEmpty()) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "no_players")));
            return;
        }
        ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "header")
                .replace("{radius}", String.valueOf(radius))));
        for (Group group : groups) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "faction_header")
                    .replace("{faction}", group.colorCode + group.factionName)));
            for (Entry info : group.players) {
                ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "player_entry")
                        .replace("{player}", info.playerName)
                        .replace("{distance}", NearbyFormat.distanceText(info.distance))));
            }
        }
    }

    /** Online players in the same world within the chunk radius, excluding the viewer and vanished players. */
    private static List<Entry> collectNearby(MineClans mineClans, ConfigWrapper messages, Player player,
            Faction playerFaction, int radius) {
        Location playerLocation = player.getLocation();
        int playerChunkX = playerLocation.getChunk().getX();
        int playerChunkZ = playerLocation.getChunk().getZ();
        String playerWorld = playerLocation.getWorld().getName();
        List<Entry> entries = new ArrayList<>();
        for (Player target : mineClans.getServer().getOnlinePlayers()) {
            if (target.equals(player) || target.hasPermission(VANISH_PERMISSION)) {
                continue;
            }
            Location targetLocation = target.getLocation();
            if (!targetLocation.getWorld().getName().equals(playerWorld)) {
                continue;
            }
            int targetChunkX = targetLocation.getChunk().getX();
            int targetChunkZ = targetLocation.getChunk().getZ();
            if (!NearbyFormat.inRadius(playerChunkX, playerChunkZ, targetChunkX, targetChunkZ, radius)) {
                continue;
            }
            Faction targetFaction = mineClans.getAPI().getFaction(target);
            String factionName = targetFaction != null
                    ? targetFaction.getName()
                    : messages.getText(BASE_PATH + "no_faction");
            double distance = NearbyFormat.distance(targetLocation.getX(), targetLocation.getZ(),
                    playerLocation.getX(), playerLocation.getZ());
            entries.add(new Entry(target.getName(), distance, factionName,
                    colorFor(targetFaction, playerFaction)));
        }
        return entries;
    }

    private static String colorFor(Faction targetFaction, Faction playerFaction) {
        boolean bothPresent = targetFaction != null && playerFaction != null;
        boolean same = bothPresent && targetFaction.getId().equals(playerFaction.getId());
        RelationType relation = bothPresent && !same ? targetFaction.getRelationType(playerFaction.getId()) : null;
        return NearbyFormat.colorFor(targetFaction != null, playerFaction != null, same, relation);
    }
}
