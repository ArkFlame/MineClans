package com.arkflame.mineclans.commands.subcommands;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.MineClansAPI;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.features.PlaytimeFeature;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.tasks.PlaytimeTracker;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.utils.LocationData;
import com.arkflame.mineclans.utils.NumberUtil;

public class FactionsWhoCommand {

    private static final String BASE_PATH = "factions.who.";

    public static void onCommand(Player player, ModernArguments args, boolean effects) {
        MineClans mineClansInstance = MineClans.getInstance();
        MineClansAPI api = mineClansInstance.getAPI();
        ConfigWrapper messages = mineClansInstance.getMessages(player);

        String requested = args.getText(1);
        MineClans.<Runnable>runDatabaseThenForEntity(player, () -> {
            Faction faction = getFaction(api, player, requested);
            if (faction == null) {
                String error = messages.getText(BASE_PATH + (requested != null ? "invalid_faction" : "not_in_faction"));
                return () -> player.sendMessage(error);
            }
            // Runs on the database lane, so the title is read now and does not wait for a /f achievements view.
            mineClansInstance.getAchievementRewards().refreshTitle(faction.getId());
            String message = buildFactionInfoMessage(messages, faction, api).trim();
            return () -> {
                player.sendMessage(message);
                if (effects) {
                    mineClansInstance.getSounds().playInfo(player);
                    mineClansInstance.getHolograms().show(player, faction);
                }
            };
        }, Runnable::run);
    }

    private static Faction getFaction(MineClansAPI api, Player player, String text) {
        if (text != null) {
            return Optional.ofNullable(api.getFaction(text))
                    .orElseGet(() -> Optional.ofNullable(api.getFactionPlayer(text))
                    .map(FactionPlayer::getFaction)
                    .orElse(null));
        }
        return api.getFaction(player);
    }

    private static String buildFactionInfoMessage(ConfigWrapper messages, Faction faction, MineClansAPI api) {
        String factionName = faction.getDisplayName();
        int onlineCount = (int) faction.getMembers().stream()
                .map(api::getFactionPlayer)
                .filter(Objects::nonNull)
                .filter(FactionPlayer::isOnline)
                .count();
        int memberCount = faction.getMembers().size();
        LocationData factionHome = faction.getHome();
        String hqCoords = Optional.ofNullable(factionHome)
                .map(loc -> loc.getBlockX() + ", " + loc.getBlockY() + ", " + loc.getBlockZ())
                .orElseGet(() -> messages.getText(BASE_PATH + "no_hq"));
        String inviteStatus = messages.getText(BASE_PATH + (faction.isOpen() ? "status_open" : "status_closed"));
        String memberList = buildMemberList(messages, faction, api);

        String formattedBalance = NumberUtil.formatBalance(faction.getBalance());
        String kills = String.valueOf(faction.getKills());
        String score = NumberUtil.formatScore(faction.getScore());
        String foundedDate = faction.getCreationDate();
        String announcement = Optional.ofNullable(faction.getAnnouncement())
                .orElseGet(() -> messages.getText(BASE_PATH + "no_announcement"));
        String discordLink = Optional.ofNullable(faction.getDiscord())
                .orElseGet(() -> messages.getText(BASE_PATH + "no_discord"));

        MineClans plugin = MineClans.getInstance();
        String earnedTitle = plugin == null ? null : plugin.getAchievementRewards().titleOf(faction.getId());
        // The title line is dropped entirely (its newline too) when the clan has not earned a title.
        String titleLine = earnedTitle == null ? ""
                : messages.getText("features.achievements.title", "%title%", earnedTitle);
        return stripDisabled(applyTitleLine(messages.getText(BASE_PATH + "format"), titleLine))
                .replace("%faction_name%", factionName)
                .replace("%online_count%", String.valueOf(onlineCount))
                .replace("%member_count%", String.valueOf(memberCount))
                .replace("%hq_coords%", hqCoords)
                .replace("%invite_status%", inviteStatus)
                .replace("%members%", ChatColors.color(memberList))
                .replace("%announcement%", messages.getText(BASE_PATH + "announcement").replace("%announcement%", announcement))
                .replace("%discord%", messages.getText(BASE_PATH + "discord").replace("%link%", discordLink))
                .replace("%balance%", formattedBalance)
                .replace("%kills%", kills)
                .replace("%score%", score)
                .replace("%founded_date%", foundedDate)
                .replace("%power%", NumberUtil.formatPower(faction.getPower()))
                .replace("%claims%", String.valueOf(faction.getClaimedLandCount()))
                .replace("%raidable%", faction.canBeRaided() ? messages.getText(BASE_PATH + "raidable") : messages.getText(BASE_PATH + "safe"))
                .replace("%max_power%", NumberUtil.formatPower(faction.getMaxPower()));
    }
    
    /** Drops the power, claims and raidable parts of the info format when those features are switched off. */
    static String stripDisabled(String format) {
        MineClans plugin = MineClans.getInstance();
        boolean claims = plugin == null || plugin.getConfigService().isEnabled("claims");
        if (!Faction.powerEnabled()) {
            format = format.replaceAll("&\\w[^&\\n%]*&\\w\\s*%power%\\s*/\\s*%max_power%", "").replace("%raidable%", "");
        }
        if (!claims) {
            format = format.replaceAll("&\\w[^&\\n%]*&\\w\\s*%claims%", "");
        }
        return format.replaceAll("(?m)^[ \\t]*\\n", "");
    }

    /**
     * Puts the title line into the info format. An empty line removes the token together with its newline, so a clan
     * without a title shows no blank line.
     */
    static String applyTitleLine(String format, String titleLine) {
        return format.replace("%achievement_title%\n", titleLine.isEmpty() ? "" : titleLine + "\n")
                .replace("%achievement_title%", titleLine);
    }

    static String buildMemberList(ConfigWrapper messages, Faction faction, MineClansAPI api) {
        Map<Rank, StringBuilder> memberLists = new HashMap<>();
        MineClans plugin = MineClans.getInstance();
        PlaytimeTracker playtimeTracker = plugin == null ? null : plugin.getPlaytimeTracker();

        for (UUID memberUUID : faction.getMembers()) {
            FactionPlayer factionPlayer = api.getFactionPlayer(memberUUID);
            Faction profileFaction = factionPlayer == null ? null : factionPlayer.getFaction();
            if (profileFaction == null || !faction.getId().equals(profileFaction.getId())) {
                continue;
            }
            Rank rank = faction.getRank(memberUUID);
            // The cached clan name first: Bukkit's name lookup can wait on a profile fetch, so it is only the fallback.
            String memberName = factionPlayer.getName() != null ? factionPlayer.getName()
                    : Bukkit.getOfflinePlayer(memberUUID).getName();
            String power = NumberUtil.formatPower(factionPlayer.getPower());
            String maxPower = NumberUtil.formatPower(factionPlayer.getMaxPower());
            String playerInfo = (Bukkit.getPlayer(memberUUID) != null ? "&a" : "&7") +
                    memberName + (Faction.powerEnabled() ? "&7[&f" + power + "/" + maxPower + "&7]" : "");
            if (playtimeTracker != null && playtimeTracker.enabled()) {
                // Cached totals only: a member still loading shows the pending mark instead of waiting.
                Long seconds = playtimeTracker.cachedTotal(memberUUID);
                playerInfo += " &7" + (seconds == null
                        ? messages.getText("features.playtime.pending")
                        : PlaytimeFeature.format(messages, seconds));
            }
            memberLists.computeIfAbsent(rank, k -> new StringBuilder()).append(playerInfo).append(", ");
        }
    
        // Order the ranks manually: Leaders first, Officers, then Members last (you can add more if needed)
        StringBuilder orderedMemberList = new StringBuilder();
        for (Rank rank : Rank.values()) {
            if (memberLists.containsKey(rank)) {
                String formattedList = memberLists.get(rank).toString();
    
                // Remove trailing comma and space, if present
                if (formattedList.endsWith(", ")) {
                    formattedList = formattedList.substring(0, formattedList.length() - 2);
                }
    
                // Add the formatted member list by rank to the output
                String formattedRankList = formatMemberList(messages, rank, new StringBuilder(formattedList));
                if (formattedRankList != null) {
                    orderedMemberList.append(formattedRankList).append("\n");
                }
            }
        }
    
        return orderedMemberList.toString().trim();  // Trim any trailing newlines
    }
    
    private static String formatMemberList(ConfigWrapper messages, Rank rank, StringBuilder members) {
        String format = messages.getText(BASE_PATH + rank.name().toLowerCase(Locale.ROOT));
    
        return format != null && !format.isEmpty() ? format.replace("%members%", members.toString()) : null;
    }
      
}
