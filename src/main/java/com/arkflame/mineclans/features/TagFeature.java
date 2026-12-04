package com.arkflame.mineclans.features;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.services.TagService;
import com.arkflame.mineclans.services.TagService.Outcome;
import com.arkflame.mineclans.utils.ColorUtil;

/**
 * /f tag [tag|clear]: the leader sets the short clan tag used in chat and %factions_tag%.
 * Toggle tag.yml; permission mineclans.tag. Colour codes need mineclans.color.
 */
public final class TagFeature extends FeatureCommand {
    public static final String PERMISSION = "mineclans.tag";

    public TagFeature(MineClans plugin) {
        super(plugin, "tag", "tag");
    }

    /** Test constructor: the feature switch and clan standing come from the seam. */
    TagFeature(MineClans plugin, FeatureSeam seam) {
        super(plugin, seam, "tag", "tag");
    }

    @Override
    public void execute(Player player, String[] args) {
        if (refuseIfDisabled(player)) {
            return;
        }
        if (!player.hasPermission(PERMISSION)) {
            send(player, "tag.no-permission");
            return;
        }
        Faction faction = faction(player, false);
        if (faction == null) {
            return;
        }
        FactionPlayer member = member(player);
        if (member == null || member.getRank() != Rank.LEADER) {
            send(player, "tag.leader-only");
            return;
        }
        TagService tags = plugin.getTagService();
        if (args.length == 0) {
            String current = tags.tagOf(faction.getId());
            send(player, current == null ? "tag.none" : "tag.current", "%tag%", current == null ? "" : current);
            return;
        }
        if (args.length > 1) {
            send(player, "tag.usage");
            return;
        }
        if ("clear".equalsIgnoreCase(args[0]) || "remove".equalsIgnoreCase(args[0])) {
            tags.clear(faction).whenComplete((outcome, error) -> reply(player, faction, outcome));
            return;
        }
        boolean allowColor = player.hasPermission(ColorUtil.COLOR_PERMISSION);
        tags.set(faction, args[0], allowColor).whenComplete((outcome, error) -> reply(player, faction, outcome));
    }

    private void reply(Player player, Faction faction, Outcome outcome) {
        MineClans.runForEntity(player, () -> {
            switch (outcome) {
                case SAVED:
                    send(player, "tag.saved", "%tag%", plugin.getTagService().tagOf(faction.getId()));
                    break;
                case CLEARED:
                    send(player, "tag.cleared");
                    break;
                case DISABLED:
                    disabled(player);
                    break;
                case TAKEN:
                    send(player, "tag.taken");
                    break;
                case TOO_SHORT:
                    send(player, "tag.too-short", "%min%", Integer.toString(plugin.getTagService().minLength()));
                    break;
                case TOO_LONG:
                    send(player, "tag.too-long", "%max%", Integer.toString(plugin.getTagService().maxLength()));
                    break;
                case BAD_CHARACTERS:
                    send(player, "tag.bad-characters");
                    break;
                case BLACKLISTED:
                    send(player, "tag.blacklisted");
                    break;
                case EMPTY:
                    send(player, "tag.usage");
                    break;
                default:
                    send(player, "error");
                    break;
            }
        });
    }
}
