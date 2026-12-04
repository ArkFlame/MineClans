package com.arkflame.mineclans.features;

import java.util.Collections;
import java.util.List;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.menus.QuestsMenu;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.services.QuestService;

public final class QuestsFeature extends FeatureCommand {
    public QuestsFeature(MineClans plugin) {
        super(plugin, "quests", QuestService.FEATURE);
    }

    @Override
    public void execute(Player player, String[] args) {
        if (args.length == 0) {
            Faction faction = faction(player, false);
            if (faction != null) {
                plugin.getQuestService().load(faction,
                        () -> MineClans.runForEntity(player, () -> {
                            if (player.isOnline()) {
                                new QuestsMenu(plugin.getQuestService(), faction, player, 1).openInventory(player);
                            }
                        }));
            }
            return;
        }
        send(player, "quests.usage");
    }

    @Override
    public List<String> complete(Player player, String[] args) {
        return Collections.emptyList();
    }
}
