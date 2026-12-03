package com.arkflame.mineclans.hooks;

import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.events.ClanEvent;
import com.arkflame.mineclans.events.ClanEventScheduler;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import me.clip.placeholderapi.expansion.Relational;

public class MineClansPlaceholder extends PlaceholderExpansion implements Relational {
    private static final String NONE = "";
    private MineClans plugin;

    public MineClansPlaceholder(MineClans plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean persist() {
        return false;
    }

    @Override
    public boolean canRegister() {
        return true;
    }

    @Override
    public String getIdentifier() {
        return "factions";
    }

    @Override
    public String getAuthor() {
        return "ArkFlame";
    }

    @Override
    public String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public String onPlaceholderRequest(Player player, String identifier) {
        String res = onPlaceholderRequest0(player, identifier);
        if (res == null) {
            return NONE;
        }
        return res;
    }

    public String onPlaceholderRequest0(Player player, String identifier) {
        if (player == null) {
            return NONE;
        }

        try {
            Player onlinePlayer = (Player) player;
            if (identifier.startsWith("leaderboard_")) {
                int position = Integer.parseInt(identifier.replace("leaderboard_", ""));
                Faction faction = MineClans.getInstance().getLeaderboardManager().getFactionByPositionCached(position);
                if (faction != null) {
                    return faction.getName();
                } else {
                    MineClans.getInstance().getLeaderboardManager().preloadPosition(position);
                    return NONE;
                }
            }

            ClanEventScheduler eventScheduler = plugin.getClanEventScheduler();
            ClanEvent currentEvent = eventScheduler.getEvent();
            ClanEvent nextEvent = eventScheduler.getNextEvent();

            switch (identifier) {
                case "event_name":
                    return currentEvent == null ? (nextEvent == null ? "" : nextEvent.getName())
                            : currentEvent.getName();
                case "event_time_left":
                    return eventScheduler.getTimeLeftFormatted();
                default:
                    break;
            }

            FactionPlayer factionPlayer = plugin.getFactionPlayerManager().getIfCached(onlinePlayer.getUniqueId());
            if (factionPlayer == null) {
                plugin.getFactionPlayerManager().preloadPlayerAsync(onlinePlayer.getUniqueId());
                return NONE;
            }
            Faction faction = factionPlayer.getFactionIfCached();

            if (faction == null) {
                return NONE;
            }

            Faction focusedFaction = plugin.getFactionManager().getFactionIfCached(faction.getFocusedFaction());
            if (focusedFaction == null && faction.getFocusedFaction() != null) {
                plugin.getFactionManager().preloadFactionAsync(faction.getFocusedFaction());
            }

            switch (identifier) {
                case "name":
                    return faction.getName();
                case "displayname":
                    return faction.getDisplayName();
                case "prefix":
                    String stars = "";
                    Rank rank = faction.getRank(player.getUniqueId());
                    if (rank == Rank.LEADER) {
                        stars = "**";
                    } else if (rank == Rank.COLEADER) {
                        stars = "*";
                    }
                    return ChatColor.GREEN + stars + faction.getDisplayName() + ChatColor.RESET + " ";
                case "online":
                    return String.valueOf(faction.getOnlineMembers().size());
                case "owner": {
                    FactionPlayer owner = plugin.getFactionPlayerManager().getIfCached(faction.getOwner());
                    if (owner == null) {
                        if (faction.getOwner() != null) {
                            plugin.getFactionPlayerManager().preloadPlayerAsync(faction.getOwner());
                        }
                        return NONE;
                    }
                    return owner.getName();
                }
                case "balance":
                    return String.valueOf(faction.getBalance());
                case "members":
                    return String.valueOf(faction.getMembers().size());
                case "focus_name":
                    return focusedFaction == null ? "" : focusedFaction.getDisplayName();
                case "focus_online":
                    return focusedFaction == null ? "" : String.valueOf(focusedFaction.getOnlineMembers().size());
                default:
                    return NONE;
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return NONE;
    }

    @Override
    public String onPlaceholderRequest(Player viewer, Player target, String identifier) {
        if (target == null) {
            return "prefix".equals(identifier) ? RelationType.NEUTRAL.getColor().toString() : "";
        }
        try {
            FactionPlayer targetPlayer = plugin.getFactionPlayerManager().getIfCached(target.getUniqueId());
            FactionPlayer viewerPlayer = viewer == null ? null
                    : plugin.getFactionPlayerManager().getIfCached(viewer.getUniqueId());
            if (targetPlayer == null) {
                plugin.getFactionPlayerManager().preloadPlayerAsync(target.getUniqueId());
            }
            if (viewerPlayer == null && viewer != null) {
                plugin.getFactionPlayerManager().preloadPlayerAsync(viewer.getUniqueId());
            }
            Faction faction = targetPlayer == null ? null : targetPlayer.getFactionIfCached();
            Faction viewerFaction = viewerPlayer == null ? null : viewerPlayer.getFactionIfCached();
            switch (identifier) {
                case "prefix": {
                    if (faction == null) {
                        return RelationType.NEUTRAL.getColor().toString();
                    }
                    String relationColor = relationColor(viewerFaction, faction);
                    String stars = targetPlayer.getRank().getStars();
                    return relationColor + stars + faction.getDisplayName() + ChatColor.RESET + " ";
                }
                case "color": {
                    if (viewerFaction == null || faction == null) {
                        return "";
                    }
                    if (viewerFaction.isFocusedFaction(faction.getId())) {
                        return ChatColor.LIGHT_PURPLE.toString();
                    }
                    RelationType relation = plugin.getFactionManager().getEffectiveRelation(viewerFaction, faction);
                    return relation == RelationType.NEUTRAL ? "" : relation.getColor().toString();
                }
                default:
                    return onRequest(target, identifier);
            }
        } catch (Exception e) {
            return "";
        }
    }

    private String relationColor(Faction viewerFaction, Faction targetFaction) {
        if (viewerFaction != null && viewerFaction.isFocusedFaction(targetFaction.getId())) {
            return ChatColor.LIGHT_PURPLE.toString();
        }
        RelationType relation = plugin.getFactionManager().getEffectiveRelation(viewerFaction, targetFaction);
        ChatColor color = relation.getColor();
        return color == null ? RelationType.NEUTRAL.getColor().toString() : color.toString();
    }
}
