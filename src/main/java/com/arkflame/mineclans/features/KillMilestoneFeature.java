package com.arkflame.mineclans.features;

import java.util.List;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.modernlib.utils.ChatColors;

/**
 * Tells a clan's online members when its kill count reaches a configured milestone (kill-milestones.yml). Each
 * threshold is announced once, on the kill that passes it. The count is already persisted by the kill itself, so no
 * extra storage is needed and a restart cannot repeat an announcement.
 *
 * <p>Called from the kill path, which runs off the server thread. It reads only the clan passed in and sends each line
 * on the recipient's own thread.
 */
public final class KillMilestoneFeature {
    public static final String FEATURE = "kill-milestones";

    private KillMilestoneFeature() {
    }

    /** Announces every milestone passed when the clan's kills went from {@code before} to {@code after}. */
    public static void announce(MineClans plugin, Faction clan, int before, int after) {
        if (plugin == null || clan == null || plugin.getConfigService() == null
                || !plugin.getConfigService().isEnabled(FEATURE)) {
            return;
        }
        List<Integer> milestones = KillMilestoneRules.parse(plugin.getConfigService().get(FEATURE, "milestones"));
        List<Integer> reached = KillMilestoneRules.crossed(before, after, milestones);
        if (reached.isEmpty()) {
            return;
        }
        for (UUID memberId : clan.getOnlineMembers()) {
            Player member = Bukkit.getPlayer(memberId);
            if (member == null) {
                continue;
            }
            for (Integer milestone : reached) {
                String[] replacements = { "%clan%", clan.getName(), "%kills%", String.valueOf(milestone) };
                MineClans.runForEntity(member, () -> ChatColors.sendMessage(member,
                        plugin.getMessages(member).getText("features.kill-milestones.reached", replacements)));
            }
        }
    }
}
