package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.utils.DurationFormat;

/** Lists clan members with their last login, online members first. */
public final class SeenFeature extends FeatureCommand {

    public SeenFeature(MineClans plugin) {
        super(plugin, "seen", "seen");
    }

    @Override
    public void execute(Player player, String[] args) {
        Faction target;
        if (args.length == 0) {
            target = faction(player, false);
            if (target == null) {
                return;
            }
        } else {
            target = resolve(args[0]);
            if (target == null) {
                send(player, "seen.invalid-faction");
                return;
            }
        }

        final Faction faction = target;
        query(player, () -> rows(faction, System.currentTimeMillis()), lines -> {
            for (String line : lines) {
                player.sendMessage(line);
            }
        });
    }

    private Faction resolve(String text) {
        Faction byName = plugin.getAPI().getFaction(text);
        if (byName != null) {
            return byName;
        }
        FactionPlayer member = plugin.getAPI().getFactionPlayer(text);
        return member == null ? null : member.getFaction();
    }

    /** Runs on the database executor: reads member data and Bukkit offline records. */
    private List<String> rows(Faction faction, long now) {
        List<Entry> entries = new ArrayList<>();
        for (UUID memberId : faction.getMembers()) {
            FactionPlayer member = plugin.getAPI().getFactionPlayer(memberId);
            OfflinePlayer offline = Bukkit.getOfflinePlayer(memberId);
            String name = member != null && member.getName() != null ? member.getName()
                    : offline.getName() != null ? offline.getName() : memberId.toString();
            entries.add(new Entry(name, offline.isOnline(), offline.getLastPlayed()));
        }
        entries.sort(Entry.ORDER);

        List<String> lines = new ArrayList<>();
        lines.add(plugin.getMessages().getText("features.seen.header", "%faction%", faction.getDisplayName()));
        for (Entry entry : entries) {
            String status;
            if (entry.online) {
                status = plugin.getMessages().getText("features.seen.online");
            } else if (entry.lastPlayed <= 0L) {
                status = plugin.getMessages().getText("features.seen.never");
            } else {
                status = plugin.getMessages().getText("features.seen.ago",
                        "%time%", DurationFormat.compactAge(now - entry.lastPlayed));
            }
            lines.add(plugin.getMessages().getText("features.seen.line",
                    "%player%", entry.name, "%status%", status));
        }
        return lines;
    }

    /** One member row. Online members first, then most recently seen. */
    private static final class Entry {
        static final Comparator<Entry> ORDER = Comparator
                .comparing((Entry e) -> !e.online)
                .thenComparing((Entry e) -> -e.lastPlayed)
                .thenComparing((Entry e) -> e.name);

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
