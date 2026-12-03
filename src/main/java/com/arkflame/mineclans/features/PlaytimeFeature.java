package com.arkflame.mineclans.features;

import java.util.UUID;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.utils.DurationFormat;

/**
 * /f playtime [player]: total online time of a clan member. Only members of your own clan can
 * be looked up. Toggle playtime.yml; permission mineclans.playtime.
 */
public final class PlaytimeFeature extends FeatureCommand {
    public static final String PERMISSION = "mineclans.playtime";

    public PlaytimeFeature(MineClans plugin) {
        super(plugin, "playtime", "playtime");
    }

    @Override
    public void execute(Player player, String[] args) {
        if (!player.hasPermission(PERMISSION)) {
            send(player, "playtime.no-permission");
            return;
        }
        Faction own = faction(player, false);
        if (own == null) {
            return;
        }
        final UUID target;
        final String name;
        if (args.length == 0) {
            target = player.getUniqueId();
            name = player.getName();
        } else {
            FactionPlayer member = plugin.getAPI().getFactionPlayer(args[0]);
            if (member == null || member.getFaction() == null || !own.getId().equals(member.getFaction().getId())) {
                send(player, "playtime.not-member");
                return;
            }
            target = member.getPlayerId();
            name = member.getName() != null ? member.getName() : args[0];
        }
        plugin.getPlaytimeTracker().persistedSeconds(target).whenComplete((persisted, error) -> {
            MineClans.runForEntity(player, () -> {
                if (error != null) {
                    send(player, "error");
                    return;
                }
                long total = (persisted == null ? 0L : persisted)
                        + plugin.getPlaytimeTracker().unflushedSeconds(target, System.currentTimeMillis());
                send(player, "playtime.line", "%player%", name, "%time%", format(total));
            });
        });
    }

    /** Human-readable total using the localized unit labels. */
    public String format(long seconds) {
        return format(plugin.getMessages(), seconds);
    }

    /** Shared with /f stats and /f info, which format cached totals with the same unit labels. */
    public static String format(ConfigWrapper messages, long seconds) {
        return DurationFormat.localized(seconds,
                messages.getText("features.playtime.unit-day"),
                messages.getText("features.playtime.unit-hour"),
                messages.getText("features.playtime.unit-minute"),
                messages.getText("features.playtime.unit-second"));
    }
}
