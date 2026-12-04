package com.arkflame.mineclans.features;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.bukkit.Bukkit;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/**
 * The plugin-backed {@link ClanStatsSource}. Clans are remembered when resolved, so later reads by id use the same
 * faction object. Reads hit the database cache and Bukkit online state, so call it on the database executor.
 */
final class LiveClanStats implements ClanStatsSource {

    private final MineClans plugin;
    private final Map<UUID, Faction> known = new HashMap<>();

    LiveClanStats(MineClans plugin) {
        this.plugin = plugin;
    }

    /** Makes a clan already in hand (for example the sender's own clan) readable by id. */
    void remember(Faction faction) {
        known.put(faction.getId(), faction);
    }

    @Override
    public UUID resolve(String text) {
        Faction byName = plugin.getAPI().getFaction(text);
        if (byName == null) {
            FactionPlayer member = plugin.getAPI().getFactionPlayer(text);
            byName = member == null ? null : member.getFaction();
        }
        if (byName == null) {
            return null;
        }
        remember(byName);
        return byName.getId();
    }

    @Override
    public String displayName(UUID clanId) {
        return faction(clanId).getDisplayName();
    }

    @Override
    public int members(UUID clanId) {
        return faction(clanId).getMembers().size();
    }

    @Override
    public int online(UUID clanId) {
        int online = 0;
        for (UUID memberId : faction(clanId).getMembers()) {
            if (Bukkit.getPlayer(memberId) != null) {
                online++;
            }
        }
        return online;
    }

    @Override
    public int kills(UUID clanId) {
        int kills = 0;
        for (UUID memberId : faction(clanId).getMembers()) {
            FactionPlayer member = plugin.getAPI().getFactionPlayer(memberId);
            if (member != null) {
                kills += member.getKills();
            }
        }
        return kills;
    }

    @Override
    public int level(UUID clanId) {
        return plugin.getClanLevelService().level(faction(clanId));
    }

    @Override
    public double bank(UUID clanId) {
        return faction(clanId).getBalance();
    }

    @Override
    public int chunks(UUID clanId) {
        return plugin.getClaimedChunks().getClaimedChunkCount(clanId);
    }

    @Override
    public int power(UUID clanId) {
        return faction(clanId).getPower();
    }

    /** Reads the clan's TASKS total with a database read, so it must run on the database lane. */
    @Override
    public int tasks(UUID clanId) {
        return plugin.getDatabaseProvider().getClanTaskDAO().load(clanId).tasks;
    }

    private Faction faction(UUID clanId) {
        Faction faction = known.get(clanId);
        if (faction == null) {
            throw new IllegalStateException("clan " + clanId + " was not resolved before reading its stats");
        }
        return faction;
    }
}
