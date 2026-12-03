package com.arkflame.mineclans.features;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.utils.ColorUtil;

public final class DescriptionFeature extends FeatureCommand {
    public DescriptionFeature(MineClans plugin) {
        super(plugin, "description", "description");
    }

    /** Length is judged on the visible text; colour codes are kept in storage and cost nothing. */
    static boolean valid(String text) {
        return text != null && text.length() <= ColorUtil.MAX_RAW_LENGTH
                && ColorUtil.visibleLength(text) >= 1 && ColorUtil.visibleLength(text) <= 120;
    }

    @Override
    public void execute(Player player, String[] args) {
        String action = args.length == 0 ? "show" : args[0].toLowerCase(Locale.ROOT);
        if (action.equals("show") && args.length <= 2) {
            Faction own = args.length < 2 ? faction(player, false) : null;
            if (args.length < 2 && own == null) {
                return;
            }
            query(player, () -> {
                Faction target = own != null ? own : plugin.getFactionManager().getFaction(args[1]);
                if (target == null) {
                    return null;
                }
                return dao().getFeatures(target.getId(), feature).getOrDefault("text", "");
            }, text -> {
                if (text == null) {
                    send(player, "description.not-found");
                } else if (text.isEmpty()) {
                    send(player, "description.empty");
                } else {
                    send(player, "description.value", "%description%", text);
                }
            });
        } else if ((action.equals("clear") && args.length == 1) || (action.equals("set") && args.length >= 2)) {
            Faction own = faction(player, true);
            if (own == null) {
                return;
            }
            String text = action.equals("clear") ? null
                    : ColorUtil.storable(String.join(" ", Arrays.copyOfRange(args, 1, args.length)),
                            player.hasPermission(ColorUtil.COLOR_PERMISSION));
            if (text != null && !valid(text)) {
                send(player, "description.invalid");
                return;
            }
            UUID id = own.getId();
            guardedWrite(player, id, () -> dao().setFeature(id, feature, "text", text),
                    changed -> send(player, text == null ? "description.cleared" : "description.saved"));
        } else {
            send(player, "description.usage");
        }
    }

    @Override
    public List<String> complete(Player player, String[] args) {
        return args.length == 1 ? Arrays.asList("show", "set", "clear") : Collections.emptyList();
    }
}
