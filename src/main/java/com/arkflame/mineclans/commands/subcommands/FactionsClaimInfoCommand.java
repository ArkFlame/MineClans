package com.arkflame.mineclans.commands.subcommands;

import java.util.UUID;

import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.MineClansAPI;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.utils.ChatColors;

/** Shows which faction owns the chunk you stand in, and that faction's power. */
public class FactionsClaimInfoCommand {
    public static final String BASE_PATH = "factions.claiminfo.";

    public static void onCommand(Player player) {
        MineClans mineClans = MineClans.getInstance();
        MineClansAPI api = mineClans.getAPI();
        ConfigWrapper messages = mineClans.getMessages();
        // Read block coordinates on the entity's thread; the worker below must not touch the world.
        Block block = player.getLocation().getBlock();
        String chunkX = String.valueOf(block.getX() >> 4);
        String chunkZ = String.valueOf(block.getZ() >> 4);

        MineClans.runDatabaseThenForEntity(player, () -> {
            Faction owner = api.getFaction(block);
            if (owner == null) {
                return messages.getText(BASE_PATH + "unclaimed")
                        .replace("%x%", chunkX)
                        .replace("%z%", chunkZ);
            }

            Faction mine = api.getFaction(player);
            String relation;
            if (mine == null) {
                relation = messages.getText(BASE_PATH + "relation_none");
            } else if (mine.getId().equals(owner.getId())) {
                relation = messages.getText(BASE_PATH + "relation_own");
            } else {
                relation = owner.getRelationType(mine).name();
            }

            double power = 0;
            double maxPower = 0;
            for (UUID memberId : owner.getMembers()) {
                FactionPlayer member = api.getFactionPlayer(memberId);
                if (member != null) {
                    power += member.getPower();
                    maxPower += member.getMaxPower();
                }
            }

            return messages.getText(BASE_PATH + "owned")
                    .replace("%faction%", owner.getDisplayName())
                    .replace("%relation%", relation)
                    .replace("%power%", String.format("%.1f", power))
                    .replace("%max_power%", String.format("%.1f", maxPower))
                    .replace("%members%", String.valueOf(owner.getMembers().size()))
                    .replace("%x%", chunkX)
                    .replace("%z%", chunkZ);
        }, text -> player.sendMessage(ChatColors.color(text)));
    }
}
