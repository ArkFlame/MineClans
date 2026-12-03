package com.arkflame.mineclans.commands.subcommands;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.MineClansAPI;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.utils.ActivityFormat;

/** Lists faction members with their last login, online members first. */
public class FactionsSeenCommand {
    public static final String BASE_PATH = "factions.seen.";

    public static void onCommand(Player player, ModernArguments args) {
        MineClans mineClans = MineClans.getInstance();
        MineClansAPI api = mineClans.getAPI();
        ConfigWrapper messages = mineClans.getMessages();
        String requested = args.getText(1);

        MineClans.runDatabaseThenForEntity(player, () -> {
            Faction faction = resolveFaction(api, player, requested);
            if (faction == null) {
                return Collections.singletonList(
                        messages.getText(BASE_PATH + (requested != null ? "invalid_faction" : "not_in_faction")));
            }
            return buildLines(messages, api, faction, System.currentTimeMillis());
        }, lines -> {
            for (String line : lines) {
                player.sendMessage(ChatColors.color(line));
            }
        });
    }

    private static Faction resolveFaction(MineClansAPI api, Player player, String text) {
        if (text == null) {
            return api.getFaction(player);
        }
        return Optional.ofNullable(api.getFaction(text))
                .orElseGet(() -> Optional.ofNullable(api.getFactionPlayer(text))
                        .map(FactionPlayer::getFaction)
                        .orElse(null));
    }

    private static List<String> buildLines(ConfigWrapper messages, MineClansAPI api, Faction faction, long now) {
        List<Entry> entries = new ArrayList<>();
        for (UUID memberId : faction.getMembers()) {
            FactionPlayer factionPlayer = api.getFactionPlayer(memberId);
            OfflinePlayer offline = Bukkit.getOfflinePlayer(memberId);
            String name = factionPlayer != null && factionPlayer.getName() != null
                    ? factionPlayer.getName()
                    : (offline.getName() != null ? offline.getName() : memberId.toString());
            boolean online = offline.isOnline();
            entries.add(new Entry(name, online, offline.getLastPlayed()));
        }
        entries.sort(Entry.ORDER);

        List<String> lines = new ArrayList<>();
        lines.add(messages.getText(BASE_PATH + "header").replace("%faction%", faction.getDisplayName()));
        for (Entry entry : entries) {
            String status = entry.online
                    ? messages.getText(BASE_PATH + "online")
                    : entry.lastPlayed <= 0L
                            ? messages.getText(BASE_PATH + "never")
                            : messages.getText(BASE_PATH + "ago")
                                    .replace("%time%", ActivityFormat.formatAge(now - entry.lastPlayed));
            lines.add(messages.getText(BASE_PATH + "line")
                    .replace("%player%", entry.name)
                    .replace("%status%", status));
        }
        return lines;
    }

    /** One member row. Online members sort first, then most recently seen. */
    private static final class Entry {
        static final Comparator<Entry> ORDER = Comparator
                .comparing((Entry e) -> !e.online)
                .thenComparing((Entry e) -> -e.lastPlayed)
                .thenComparing(e -> e.name);

        final String name;
        final boolean online;
        final long lastPlayed;

        Entry(String name, boolean online, long lastPlayed) {
            this.name = name;
            this.online = online;
            this.lastPlayed = lastPlayed;
        }
    }
}
