package com.arkflame.mineclans.features;

import java.util.UUID;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;

/**
 * {@code /f compare <clan> <clan>}: the clan summary of {@code /f stats} side by side, with the leading side marked on
 * each row. Read-only, so the sender does not need a clan. Reads run on the database executor.
 */
public final class CompareFeature extends FeatureCommand {
    public static final String PERMISSION = "mineclans.compare";

    public CompareFeature(MineClans plugin) {
        super(plugin, "compare", "compare");
    }

    @Override
    public void execute(Player player, String[] args) {
        if (!player.hasPermission(PERMISSION)) {
            send(player, "no-permission");
            return;
        }
        LiveClanStats stats = new LiveClanStats(plugin);
        CompareReport.Plan plan = CompareReport.plan(args, stats);
        if (plan.error != null) {
            send(player, plan.error);
            return;
        }
        final UUID left = plan.left;
        final UUID right = plan.right;
        query(player, () -> CompareReport.lines(stats, left, right, showBank(), showTasks(), this::message), lines -> {
            for (String line : lines) {
                player.sendMessage(line);
            }
        });
    }

    private boolean showBank() {
        return plugin.getConfigService().getBoolean(feature, "show-bank", true);
    }

    /** The TASKS row shows only while the tasks counter is on, so a switched-off counter adds no row of zeros. */
    private boolean showTasks() {
        return plugin.getTaskService() != null && plugin.getTaskService().isEnabled();
    }

    private String message(String key, String... replacements) {
        return plugin.getMessages().getText("features.compare." + key, replacements);
    }
}
