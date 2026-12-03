package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.Relation;

/**
 * War scoreboard for /f war: every clan you have declared an enemy, with the kills each side
 * has scored on the other since the enemy relation was declared. Kills are recorded by
 * {@code ClanCombatOps} and the tally is cleared when the enemy relation ends.
 */
public final class WarsFeature extends FeatureCommand {
    public static final String PERMISSION = "mineclans.war";

    public WarsFeature(MineClans plugin) {
        super(plugin, "war", "war");
    }

    @Override
    public void execute(Player player, String[] args) {
        if (!player.hasPermission(PERMISSION)) {
            send(player, "war.no-permission");
            return;
        }
        Faction faction = faction(player, false);
        if (faction == null) {
            return;
        }
        final UUID factionId = faction.getId();
        final List<UUID> enemies = new ArrayList<>();
        for (Map.Entry<UUID, Relation> entry : faction.getRelations().entrySet()) {
            if (entry.getValue().getRelationType() == RelationType.ENEMY) {
                enemies.add(entry.getKey());
            }
        }
        query(player, () -> lines(factionId, enemies), lines -> {
            for (String line : lines) {
                player.sendMessage(line);
            }
        });
    }

    /** Pure rule shared by the view and the tests: who is ahead of the other side. */
    public static String status(long mine, long theirs) {
        if (mine > theirs) {
            return "leading";
        }
        return mine < theirs ? "trailing" : "tied";
    }

    /** Runs on the database executor: reads the kill tallies for each enemy clan. */
    private List<String> lines(UUID factionId, List<UUID> enemies) {
        List<String> lines = new ArrayList<>();
        if (enemies.isEmpty()) {
            lines.add(message("empty"));
            return lines;
        }
        lines.add(message("header"));
        for (UUID enemyId : enemies) {
            long mine = plugin.getDatabaseProvider().getWarKillDAO().kills(factionId, enemyId);
            long theirs = plugin.getDatabaseProvider().getWarKillDAO().kills(enemyId, factionId);
            Faction enemy = plugin.getFactionManager().getFaction(enemyId);
            String name = enemy != null ? enemy.getDisplayName() : enemyId.toString();
            lines.add(message("line-" + status(mine, theirs), "%enemy%", name,
                    "%mine%", Long.toString(mine), "%theirs%", Long.toString(theirs)));
        }
        return lines;
    }

    private String message(String key, String... replacements) {
        return plugin.getMessages().getText("features.war." + key, replacements);
    }
}
