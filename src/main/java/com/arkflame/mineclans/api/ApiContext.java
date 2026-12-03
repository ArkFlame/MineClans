package com.arkflame.mineclans.api;

import java.util.UUID;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.managers.FactionManager;
import com.arkflame.mineclans.managers.FactionPlayerManager;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.redis.RedisProvider;

/** Shared state and lookups behind the package-private API delegates. */
final class ApiContext {
    final FactionManager factionManager;
    final FactionPlayerManager factionPlayerManager;
    final DatabaseProvider provider;
    final RedisProvider redisProvider;
    /** The public facade, so subclasses overriding its lookups still affect every delegate. */
    MineClansAPI facade;

    ApiContext(FactionManager factionManager, FactionPlayerManager factionPlayerManager,
            DatabaseProvider provider, RedisProvider redisProvider) {
        this.factionManager = factionManager;
        this.factionPlayerManager = factionPlayerManager;
        this.provider = provider;
        this.redisProvider = redisProvider;
    }

    Faction getFaction(Player player) {
        if (player == null) {
            return null;
        }
        FactionPlayer factionPlayer = factionPlayerManager.getOrLoad(player.getUniqueId());
        return factionPlayer != null ? factionPlayer.getFaction() : null;
    }

    Faction getFaction(String name) {
        return factionManager.getFaction(name);
    }

    Faction getFaction(UUID id) {
        if (facade != null) {
            return facade.getFaction(id);
        }
        return factionManager.getFaction(id);
    }

    FactionPlayer getFactionPlayer(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        return factionPlayerManager.getOrLoad(uuid);
    }

    FactionPlayer getFactionPlayer(Player player) {
        if (player == null) {
            return null;
        }
        return getFactionPlayer(player.getUniqueId());
    }

    FactionPlayer getFactionPlayer(String name) {
        if (name != null) {
            return factionPlayerManager.getOrLoad(name);
        }
        return null;
    }

    boolean isSameFaction(FactionPlayer factionPlayer, FactionPlayer factionPlayer2) {
        if (factionPlayer == null || factionPlayer2 == null) {
            return false;
        }
        return isSameFaction(factionPlayer.getFaction(), factionPlayer2.getFaction());
    }

    boolean isSameFaction(Faction faction, Faction faction2) {
        if (faction == null || faction2 == null) {
            return false;
        }
        return faction.getId().equals(faction2.getId());
    }

    ClaimedChunks getClaimedChunks() {
        if (facade != null) {
            return facade.getClaimedChunks();
        }
        return MineClans.getInstance().getClaimedChunks();
    }

}
