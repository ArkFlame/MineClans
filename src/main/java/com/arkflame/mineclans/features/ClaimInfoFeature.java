package com.arkflame.mineclans.features;

import java.util.UUID;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.utils.LocationData;

/** Shows which clan owns the chunk you stand in, its relation to you, and its power. */
public final class ClaimInfoFeature extends FeatureCommand {

    public ClaimInfoFeature(MineClans plugin) {
        super(plugin, "claiminfo", "claiminfo");
    }

    @Override
    public void execute(Player player, String[] args) {
        // Claim lookup is in-memory and must happen on the player's thread.
        LocationData location = new LocationData(player.getLocation(), MineClans.getServerId());
        ChunkCoordinate claim = plugin.getClaimedChunks().getChunkAt(location);
        int chunkX = location.getBlockX() >> 4;
        int chunkZ = location.getBlockZ() >> 4;
        FactionPlayer viewer = member(player);
        Faction mine = viewer == null ? null : viewer.getFaction();

        query(player, () -> {
            Faction owner = claim == null ? null : plugin.getAPI().getFaction(claim.getFactionId());
            if (owner == null) {
                return plugin.getMessages().getText("features.claiminfo.unclaimed",
                        "%x%", String.valueOf(chunkX), "%z%", String.valueOf(chunkZ));
            }
            return describe(owner, mine, chunkX, chunkZ);
        }, text -> player.sendMessage(text));
    }

    /** Runs on the database executor; reads member power through the API. */
    private String describe(Faction owner, Faction mine, int chunkX, int chunkZ) {
        String relation;
        if (mine == null) {
            relation = plugin.getMessages().getText("features.claiminfo.relation-none");
        } else if (mine.getId().equals(owner.getId())) {
            relation = plugin.getMessages().getText("features.claiminfo.relation-own");
        } else {
            relation = owner.getRelationType(mine).name();
        }

        double power = 0;
        double maxPower = 0;
        for (UUID memberId : owner.getMembers()) {
            FactionPlayer member = plugin.getAPI().getFactionPlayer(memberId);
            if (member != null) {
                power += member.getPower();
                maxPower += member.getMaxPower();
            }
        }

        return plugin.getMessages().getText("features.claiminfo.owned",
                "%x%", String.valueOf(chunkX),
                "%z%", String.valueOf(chunkZ),
                "%faction%", owner.getDisplayName(),
                "%relation%", relation,
                "%power%", String.format("%.1f", power),
                "%max_power%", String.format("%.1f", maxPower),
                "%members%", String.valueOf(owner.getMembers().size()));
    }
}
