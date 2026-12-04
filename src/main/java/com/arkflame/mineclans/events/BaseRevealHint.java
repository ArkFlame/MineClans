package com.arkflame.mineclans.events;

import java.util.ArrayList;
import java.util.List;

import org.bukkit.Location;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.utils.LocationData;
import com.arkflame.mineclans.utils.Titles;

/**
 * Bukkit side of the base-reveal event. Homes come from the in-memory clan cache, so neither the action-bar hint nor
 * {@code /f events bases} reads the database. The viewer's own clan and its allies are not enemies and are skipped.
 * Call {@link #show} on the viewer's own region thread.
 */
public final class BaseRevealHint {
    private BaseRevealHint() {
    }

    /** Enemy clan homes in the viewer's world, from the cache. A viewer with no clan sees every clan as an enemy. */
    public static List<BaseRevealRules.Home> enemyHomes(MineClans plugin, Player viewer) {
        FactionPlayer self = plugin.getAPI().getFactionPlayer(viewer);
        Faction mine = self == null ? null : self.getFaction();
        String world = viewer.getWorld() == null ? null : viewer.getWorld().getName();
        List<BaseRevealRules.Home> homes = new ArrayList<>();
        if (world == null) {
            return homes;
        }
        for (Faction clan : plugin.getFactionManager().cachedFactionsWithHome()) {
            if (mine != null && (clan.getId().equals(mine.getId())
                    || mine.getRelationType(clan.getId()) == RelationType.ALLY)) {
                continue;
            }
            LocationData home = clan.getHome();
            if (home == null || !world.equals(home.getWorldName())) {
                continue;
            }
            homes.add(new BaseRevealRules.Home(clan.getName(), home.getX(), home.getZ()));
        }
        return homes;
    }

    /** Action-bar hint: the nearest enemy homes with arrows and distances. Nothing is sent when no home is known. */
    public static void show(MineClans plugin, Player viewer) {
        Location at = viewer.getLocation();
        List<String> lines = BaseRevealRules.hintLines(enemyHomes(plugin, viewer), at.getX(), at.getZ(), at.getYaw(),
                BaseRevealRules.HINT_COUNT);
        if (lines.isEmpty()) {
            return;
        }
        Titles.sendActionBar(viewer, String.join("  ", lines));
    }
}
