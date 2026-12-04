package com.arkflame.mineclans.features;

import java.util.List;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;

/**
 * {@code /f tasks}: the clan's TASKS counter with its quest, event and event-win parts. The read runs on the database
 * lane and the reply is sent on the player's own thread. Hidden (reply {@code disabled}) while {@code tasks.yml} has
 * {@code enabled: false}.
 */
public final class TasksFeature extends FeatureCommand {
    public static final String PERMISSION = "mineclans.tasks";

    public TasksFeature(MineClans plugin) {
        super(plugin, "tasks", "tasks");
    }

    /** The switch is tasks.yml's own {@code enabled}, not a feature file, so this overrides the generic check. */
    @Override
    public boolean enabled() {
        return plugin.getTaskService() != null && plugin.getTaskService().isEnabled();
    }

    @Override
    public void execute(Player player, String[] args) {
        if (refuseIfDisabled(player)) {
            return;
        }
        if (!player.hasPermission(PERMISSION)) {
            send(player, "no-permission");
            return;
        }
        final Faction faction = faction(player, false);
        if (faction == null) {
            return;
        }
        query(player, () -> {
            com.arkflame.mineclans.providers.daos.sql.ClanTaskDAO dao = plugin.getDatabaseProvider().getClanTaskDAO();
            return new View(dao.load(faction.getId()), dao.rankOf(faction.getId()));
        }, view -> {
            // The next upgrade waiting on tasks is the smallest tasks rule above the clan's count (read in memory).
            List<Integer> requirements = new java.util.ArrayList<>();
            if (plugin.getUpgradesService() != null) {
                for (com.arkflame.mineclans.services.UpgradeType type
                        : com.arkflame.mineclans.services.UpgradeType.values()) {
                    com.arkflame.mineclans.services.UpgradesService.Tier tier =
                            plugin.getUpgradesService().nextTier(faction, type);
                    if (tier != null) {
                        requirements.add(tier.tasksRequired());
                    }
                }
            }
            Integer next = TasksReport.nextRequirement(requirements, view.totals.tasks);
            List<String> lines = TasksReport.lines(faction.getDisplayName(), view.totals, view.rank, next,
                    this::message);
            for (String line : lines) {
                player.sendMessage(line);
            }
        });
    }

    /** What the database lane reads for one reply: the clan's totals and its rank (0 when unranked). */
    private static final class View {
        final com.arkflame.mineclans.providers.daos.sql.ClanTaskDAO.Totals totals;
        final int rank;

        View(com.arkflame.mineclans.providers.daos.sql.ClanTaskDAO.Totals totals, int rank) {
            this.totals = totals;
            this.rank = rank;
        }
    }

    private String message(String key, String... replacements) {
        return plugin.getMessages().getText("features.tasks." + key, replacements);
    }
}
