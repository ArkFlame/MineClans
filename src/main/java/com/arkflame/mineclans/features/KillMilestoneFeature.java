package com.arkflame.mineclans.features;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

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

    /** Invalid entries already reported, so each bad value is logged once per server run rather than on every kill. */
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    private KillMilestoneFeature() {
    }

    /** The last parsed configuration and the value it was parsed from. Replaced as one object, so readers never mix them. */
    private static final class Parsed {
        final Object source;
        final List<Integer> milestones;

        Parsed(Object source, List<Integer> milestones) {
            this.source = source;
            this.milestones = milestones;
        }
    }

    private static volatile Parsed parsed;

    /**
     * The milestones for the configured value. The config read returns the same list object until a reload, so a kill
     * reuses the parsed list instead of rebuilding it. A reload brings a new object and the parse runs once again.
     */
    static List<Integer> milestonesFor(MineClans plugin, Object configured) {
        Parsed cached = parsed;
        if (cached != null && cached.source == configured) {
            return cached.milestones;
        }
        List<Integer> milestones = KillMilestoneRules.parse(configured);
        warnInvalidOnce(plugin, configured);
        parsed = new Parsed(configured, milestones);
        return milestones;
    }

    /** Logs one warning per distinct invalid entry in kill-milestones.yml; valid entries are ignored. */
    static void warnInvalidOnce(MineClans plugin, Object configured) {
        for (String entry : KillMilestoneRules.claimNewInvalid(WARNED, configured)) {
            plugin.getLogger().warning("kill-milestones.yml: ignoring invalid milestone '" + entry
                    + "'. Use a positive whole number such as 25.");
        }
    }

    /** Announces every milestone passed when the clan's kills went from {@code before} to {@code after}. */
    public static void announce(MineClans plugin, Faction clan, int before, int after) {
        if (plugin == null || clan == null || plugin.getConfigService() == null
                || !plugin.getConfigService().isEnabled(FEATURE)) {
            return;
        }
        Object configured = plugin.getConfigService().get(FEATURE, "milestones");
        List<Integer> milestones = milestonesFor(plugin, configured);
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
