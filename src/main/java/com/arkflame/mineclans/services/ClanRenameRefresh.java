package com.arkflame.mineclans.services;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.features.LeaderboardFeature;
import com.arkflame.mineclans.hooks.BlueMapIntegration;
import com.arkflame.mineclans.hooks.DynmapIntegration;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.ChunkCoordinate;

/**
 * Refreshes every display or cache that holds a clan's name after {@code /f rename}. The name index, the clan object
 * and the database row are changed in the rename itself; this covers the copies made after that.
 *
 * <p>Not covered, on purpose: chat format and placeholders read the name live on every use; relations, invites and
 * join requests are keyed by clan id; the bank and audit logs keep the old name as history; the achievement title
 * cache holds no name; the clan tag is separate from the name. Open inventory titles cannot be changed by Bukkit
 * after the inventory is opened, so they update the next time the menu is opened (see HANDOFF).
 */
public final class ClanRenameRefresh {

    /** One hook per copy of the name that needs work. Each is called once per rename. */
    public interface Hooks {
        /** Dynmap and BlueMap area markers of every chunk the clan owns: the description line carries the name. */
        void claimMarkers(UUID clanId);

        /** Live claim holograms shown to viewers of this clan's land. */
        void holograms(UUID clanId);

        /** Cached leaderboard pages, which hold clan names. */
        void leaderboard();
    }

    private ClanRenameRefresh() {
    }

    /**
     * Runs every hook. A hook that throws does not stop the others; its failure is returned as a text line for the
     * caller to log. Returns an empty list when everything refreshed.
     */
    public static List<String> run(UUID clanId, String oldName, String newName, Hooks hooks) {
        List<String> failures = new ArrayList<>();
        if (clanId == null || newName == null || hooks == null) {
            return failures;
        }
        attempt(failures, "claimMarkers", () -> hooks.claimMarkers(clanId));
        attempt(failures, "holograms", () -> hooks.holograms(clanId));
        attempt(failures, "leaderboard", hooks::leaderboard);
        return failures;
    }

    private static void attempt(List<String> failures, String name, Runnable hook) {
        try {
            hook.run();
        } catch (RuntimeException error) {
            failures.add(name + ": " + error);
        }
    }

    /** The real hooks, wired to the live plugin services. Each call is cheap; marker work is batched by its owner. */
    public static Hooks production(MineClans plugin) {
        return new Hooks() {
            @Override
            public void claimMarkers(UUID clanId) {
                if (plugin.getClaimedChunks() == null) {
                    return;
                }
                DynmapIntegration dynmap = plugin.getDynmapIntegration();
                BlueMapIntegration blueMap = plugin.getBlueMapIntegration();
                for (ChunkCoordinate chunk : plugin.getClaimedChunks().getClaimedChunks(clanId)) {
                    if (dynmap != null) {
                        dynmap.updateFactionClaim(chunk, clanId);
                    }
                    if (blueMap != null) {
                        blueMap.updateFactionClaim(chunk, clanId);
                    }
                }
            }

            @Override
            public void holograms(UUID clanId) {
                Faction clan = plugin.getFactionManager() == null ? null
                        : plugin.getFactionManager().getFactionIfCached(clanId);
                if (clan != null && plugin.getHolograms() != null) {
                    plugin.getHolograms().refreshClan(clan);
                }
            }

            @Override
            public void leaderboard() {
                LeaderboardFeature.invalidateCache();
            }
        };
    }
}
