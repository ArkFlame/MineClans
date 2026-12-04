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
        query(player, () -> plugin.getDatabaseProvider().getClanTaskDAO().load(faction.getId()), totals -> {
            List<String> lines = TasksReport.lines(faction.getDisplayName(), totals, this::message);
            for (String line : lines) {
                player.sendMessage(line);
            }
        });
    }

    private String message(String key, String... replacements) {
        return plugin.getMessages().getText("features.tasks." + key, replacements);
    }
}
