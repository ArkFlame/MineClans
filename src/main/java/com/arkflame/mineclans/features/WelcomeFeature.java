package com.arkflame.mineclans.features;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.services.WelcomeService;
import com.arkflame.mineclans.utils.ColorUtil;
import com.arkflame.mineclans.services.WelcomeService.Outcome;
import com.arkflame.mineclans.services.WelcomeService.Text;

/**
 * /f welcome [title | subtitle|clear]: the leader sets the title shown to players who join the
 * clan. Toggle welcome.yml; permission mineclans.welcome.
 */
public final class WelcomeFeature extends FeatureCommand {
    public static final String PERMISSION = "mineclans.welcome";

    public WelcomeFeature(MineClans plugin) {
        super(plugin, "welcome", "welcome");
    }

    /** Test constructor: the feature switch and clan standing come from the seam. */
    WelcomeFeature(MineClans plugin, FeatureSeam seam) {
        super(plugin, seam, "welcome", "welcome");
    }

    @Override
    public void execute(Player player, String[] args) {
        if (refuseIfDisabled(player)) {
            return;
        }
        if (!player.hasPermission(PERMISSION)) {
            send(player, "welcome.no-permission");
            return;
        }
        Faction faction = faction(player, false);
        if (faction == null) {
            return;
        }
        FactionPlayer member = member(player);
        if (member == null || member.getRank() != Rank.LEADER) {
            send(player, "welcome.leader-only");
            return;
        }
        WelcomeService welcome = plugin.getWelcomeService();
        if (args.length == 0) {
            showCurrent(player, faction, welcome);
            return;
        }
        if (args.length == 1 && "clear".equalsIgnoreCase(args[0])) {
            welcome.clear(faction).whenComplete((outcome, error) -> reply(player, outcome));
            return;
        }
        welcome.set(faction, String.join(" ", args), player.hasPermission(ColorUtil.COLOR_PERMISSION))
                .whenComplete((outcome, error) -> reply(player, outcome));
    }

    private void showCurrent(Player player, Faction faction, WelcomeService welcome) {
        Text text = welcome.messageOf(faction.getId());
        if (text == null) {
            send(player, "welcome.none");
            return;
        }
        send(player, "welcome.current", "%title%", text.title, "%subtitle%", text.subtitle);
    }

    private void reply(Player player, Outcome outcome) {
        MineClans.runForEntity(player, () -> {
            switch (outcome) {
                case SAVED:
                    send(player, "welcome.saved");
                    break;
                case CLEARED:
                    send(player, "welcome.cleared");
                    break;
                case DISABLED:
                    disabled(player);
                    break;
                case EMPTY:
                    send(player, "welcome.usage");
                    break;
                case TOO_LONG:
                    send(player, "welcome.too-long", "%max%", Integer.toString(plugin.getWelcomeService().maxLength()));
                    break;
                default:
                    send(player, "error");
                    break;
            }
        });
    }
}
