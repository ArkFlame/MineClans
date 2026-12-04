package com.arkflame.mineclans.commands;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.features.*;

/**
 * The features {@code /f} dispatches by name: each one parses its own arguments, so they are listed here rather than
 * in {@link FactionsSubcommands}. Order matters: it is the order tab completion and help read them in.
 */
final class FactionsFeatureRegistry {

    private FactionsFeatureRegistry() {
    }

    /** Every feature that exists on this server, or an empty list when no plugin instance is running (tests). */
    static List<FeatureCommand> load() {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null) {
            return Collections.emptyList();
        }
        List<FeatureCommand> commands = new ArrayList<>();
        for (FeatureCommand feature : Arrays.asList(new WarpsFeature(plugin), new com.arkflame.mineclans.features.HomesFeature(plugin), new DescriptionFeature(plugin),
                plugin.getClaimFlags(), new LeaderboardFeature(plugin), new InviteExpiryFeature(plugin),
                new com.arkflame.mineclans.features.BordersFeature(plugin),
                new RelationsFeature(plugin), new RolesFeature(plugin), plugin.getAutoClaim(),
                new QuestsFeature(plugin), new PerksFeature(plugin), new LevelFeature(plugin),
                new ChatSpyFeature(plugin), new SeenFeature(plugin), new CompareFeature(plugin),
                new AchievementsFeature(plugin), new ClaimInfoFeature(plugin),
                new BankLogFeature(plugin), new StatsFeature(plugin), new WarsFeature(plugin),
                new TagFeature(plugin), new WelcomeFeature(plugin), new PlaytimeFeature(plugin),
                new StuckFeature(plugin), new com.arkflame.mineclans.features.SlowChatFeature(plugin),
                new com.arkflame.mineclans.features.RadarFeature(plugin),
                new com.arkflame.mineclans.features.TasksFeature(plugin))) {
            if (feature != null) {
                commands.add(feature);
            }
        }
        return commands;
    }
}
