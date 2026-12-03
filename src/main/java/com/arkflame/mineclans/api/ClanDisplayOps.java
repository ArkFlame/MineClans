package com.arkflame.mineclans.api;

import java.util.UUID;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/** Package-private delegate behind {@link MineClansAPI}; call through the facade. */
final class ClanDisplayOps {
    private final ApiContext ctx;

    ClanDisplayOps(ApiContext ctx) {
        this.ctx = ctx;
    }

    String getFactionDisplayName(UUID factionId) {
        if (factionId == null) {
            return "";
        }
        Faction faction = ctx.getFaction(factionId);
        if (faction == null) {
            return "";
        }
        return faction.getDisplayName();
    }

    String getFactionDisplayName(Player target) {
        if (target == null) {
            return "";
        }
        Faction faction = ctx.getFaction(target);
        if (faction == null) {
            return "";
        }
        return faction.getDisplayName();
    }

    String getRankStars(UUID uniqueId) {
        if (uniqueId == null) {
            return "";
        }
        FactionPlayer factionPlayer = ctx.getFactionPlayer(uniqueId);
        if (factionPlayer == null) {
            return "";
        }
        return factionPlayer.getRank().getStars();
    }

    String getRelationColor(Player viewer, Player target) {
        if (viewer == null || target == null) {
            return RelationType.NEUTRAL.getColor().toString();
        }
        Faction viewerFaction = ctx.getFaction(viewer);
        Faction targetFaction = ctx.getFaction(target);
        if (viewerFaction == null || targetFaction == null) {
            return RelationType.NEUTRAL.getColor().toString();
        }
        RelationType relation = ctx.factionManager.getEffectiveRelation(viewerFaction.getName(), targetFaction.getName());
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

    boolean isFocusedFaction(Player viewer, Player target) {
        Faction viewerFaction = ctx.getFaction(viewer);
        Faction targetFaction = ctx.getFaction(target);
        if (viewerFaction == null || targetFaction == null) {
            return false;
        }
        return viewerFaction.isFocusedFaction(targetFaction.getId());
    }

}
