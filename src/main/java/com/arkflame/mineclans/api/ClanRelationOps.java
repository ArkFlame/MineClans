package com.arkflame.mineclans.api;

import java.util.UUID;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.events.EventDispatcher;
import com.arkflame.mineclans.api.events.RelationChangeEvent;
import com.arkflame.mineclans.api.events.WarDeclaredEvent;
import com.arkflame.mineclans.api.results.SetRelationResult;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.Relation;

/** Package-private delegate behind {@link MineClansAPI}; call through the facade. */
final class ClanRelationOps {
    private final ApiContext ctx;

    ClanRelationOps(ApiContext ctx) {
        this.ctx = ctx;
    }

    /**
     * True when both handles name the same clan. Compares ids, not instances: two
     * cache entries for one clan are distinct objects and must still count as self.
     */
    static boolean isSelfTarget(Faction faction, Faction otherFaction) {
        if (faction == null || otherFaction == null) {
            return false;
        }
        UUID id = faction.getId();
        return id != null && id.equals(otherFaction.getId());
    }

    SetRelationResult setRelation(Player player, String otherFactionName, String relationName) {
        relationName = relationName.toUpperCase();

        RelationType relationType;
        try {
            relationType = RelationType.valueOf(relationName);
        } catch (IllegalArgumentException e) {
            return new SetRelationResult(SetRelationResult.SetRelationResultState.INVALID_RELATION_TYPE, null, null,
                    null, null);
        }

        Faction faction = ctx.getFaction(player);
        if (faction == null) {
            return new SetRelationResult(SetRelationResult.SetRelationResultState.NO_FACTION, null, null, null, null);
        }

        Faction otherFaction = ctx.getFaction(otherFactionName);
        if (otherFaction == null) {
            return new SetRelationResult(SetRelationResult.SetRelationResultState.OTHER_FACTION_NOT_FOUND, faction,
                    null, null, null);
        }

        if (isSelfTarget(faction, otherFaction)) {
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

        ctx.factionManager.updateFactionRelation(faction.getId(), otherFactionId, relationName);
        ctx.provider.getRelationsDAO().insertOrUpdateRelation(factionId, otherFactionId, relationName);
        if (currentRelation != null && currentRelation.getRelationType() == RelationType.ENEMY
                && relationType != RelationType.ENEMY && MineClans.getInstance().getWarService() != null) {
            // Leaving the enemy relation forgets the running war and its kill tally.
            MineClans.getInstance().getWarService().forget(factionId, otherFactionId);
        }
        if (relationType == RelationType.ENEMY && MineClans.getInstance().getWebhookService() != null) {
            MineClans.getInstance().getWebhookService().clanWar(faction.getName(), otherFaction.getName(),
                    player == null ? null : player.getName());
        }

        if (relationType == RelationType.ENEMY) {
            if (MineClans.getInstance().getWarService() != null) {
                MineClans.getInstance().getWarService().declare(factionId, otherFactionId);
            }
            EventDispatcher.fire(new WarDeclaredEvent(player, faction, otherFaction));
        }

        // Send update to redis
        ctx.redisProvider.updateRelation(factionId, otherFactionId, relationType);
        return new SetRelationResult(SetRelationResult.SetRelationResultState.SUCCESS, faction, otherFaction,
                relationType, otherRelation);
    }

    RelationType getRelation(Player player, String otherFactionName) {
        // Get the player's faction
        Faction faction = ctx.getFaction(player);
        if (faction == null) {
            return RelationType.NEUTRAL; // Player is not in a faction
        }

        // Get the other faction by name
        Faction otherFaction = ctx.getFaction(otherFactionName);
        if (otherFaction == null) {
            return RelationType.NEUTRAL; // Other faction not found
        }

        // Get the relation type between the factions
        return ctx.factionManager.getEffectiveRelation(faction.getName(), otherFaction.getName());
    }

}
