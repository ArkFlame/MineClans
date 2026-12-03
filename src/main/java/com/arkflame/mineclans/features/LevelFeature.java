package com.arkflame.mineclans.features;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.services.ClanLevelService;

/** Shows the calling clan's level summary. */
public final class LevelFeature extends FeatureCommand {
    public LevelFeature(MineClans plugin) {
        super(plugin, "level", ClanLevelService.FEATURE);
    }

    @Override
    public void execute(Player player, String[] args) {
        Faction faction = faction(player, false);
        if (faction == null) {
            return;
        }
        ClanLevelService service = plugin.getClanLevelService();
        long next = service.nextLevelExperience(faction);
        String target = next < 0 ? "MAX" : Long.toString(next);
        send(player, "levels.info",
                "%level%", Integer.toString(service.level(faction)),
                "%xp%", Long.toString(service.experience(faction)),
                "%next%", target,
                "%points%", Integer.toString(service.upgradePoints(faction)));
    }
}
