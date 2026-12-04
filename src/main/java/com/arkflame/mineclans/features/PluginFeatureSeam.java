package com.arkflame.mineclans.features;

import java.util.UUID;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/** Production {@link FeatureSeam}: every answer comes from the live plugin, exactly as the commands read it before. */
final class PluginFeatureSeam implements FeatureSeam {

    private final MineClans plugin;

    PluginFeatureSeam(MineClans plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean enabled(String feature) {
        return FeatureCommand.enabled(plugin.getConfigService(), feature);
    }

    @Override
    public Standing standing(UUID playerId) {
        FactionPlayer member = plugin.getFactionPlayerManager().getIfCached(playerId);
        if (member == null) {
            return null;
        }
        Faction clan = member.getFaction();
        return new Standing(clan, clan == null ? null : member.getRank());
    }

    @Override
    public long longSetting(String feature, String path, long fallback) {
        return plugin.getConfigService().getLong(feature, path, fallback);
    }

    @Override
    public int intSetting(String feature, String path, int fallback) {
        return plugin.getConfigService().getInt(feature, path, fallback);
    }

    @Override
    public void reply(Player player, String key, String... replacements) {
        player.sendMessage(plugin.getMessages().getText("features." + key, replacements));
    }
}
