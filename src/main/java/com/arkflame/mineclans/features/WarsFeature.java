package com.arkflame.mineclans.features;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.models.Relation;
import com.arkflame.mineclans.providers.daos.sql.WarHistoryDAO;

/**
 * War commands under {@code /f war}:
 * <ul>
 * <li>{@code /f war} shows the kill scoreboard against every enemy clan;</li>
 * <li>{@code /f war history [page]} lists the clan's finished wars;</li>
 * <li>{@code /f war end <clan>} ends a running war by mutual agreement (clan leader or co-leader).</li>
 * </ul>
 * Kills are recorded by {@code ClanCombatOps}; war results and rewards are settled by {@code WarService}.
 */
public final class WarsFeature extends FeatureCommand {
    public static final String PERMISSION = "mineclans.war";
    static final int HISTORY_PAGE_SIZE = 8;

    public WarsFeature(MineClans plugin) {
        super(plugin, "war", "war");
    }

    @Override
    public void execute(Player player, String[] args) {
        if (!player.hasPermission(PERMISSION)) {
            send(player, "war.no-permission");
            return;
        }
        if (args.length > 0 && "history".equalsIgnoreCase(args[0])) {
            history(player, args);
            return;
        }
        if (args.length > 0 && "end".equalsIgnoreCase(args[0])) {
            end(player, args);
            return;
        }
        if (args.length > 0) {
            send(player, "war.usage");
            return;
        }
        scoreboard(player);
    }

    private void scoreboard(Player player) {
        Faction faction = faction(player, false);
        if (faction == null) {
            return;
        }
        final UUID factionId = faction.getId();
        final List<UUID> enemies = new ArrayList<>();
        for (Map.Entry<UUID, Relation> entry : faction.getRelations().entrySet()) {
            if (entry.getValue().getRelationType() == RelationType.ENEMY) {
                enemies.add(entry.getKey());
            }
        }
        query(player, () -> lines(factionId, enemies), lines -> {
            for (String line : lines) {
                player.sendMessage(line);
            }
        });
    }

    private void history(Player player, String[] args) {
        if (args.length > 2) {
            send(player, "war.history-usage");
            return;
        }
        int requested = 1;
        if (args.length == 2) {
            requested = parsePage(args[1]);
            if (requested < 1) {
                send(player, "war.history-usage");
                return;
            }
        }
        Faction faction = faction(player, false);
        if (faction == null) {
            return;
        }
        final UUID factionId = faction.getId();
        final int page = requested;
        query(player, () -> historyLines(factionId, page), lines -> {
            for (String line : lines) {
                player.sendMessage(line);
            }
        });
    }

    private void end(Player player, String[] args) {
        FactionPlayer member = member(player);
        if (member == null || member.getFaction() == null) {
            send(player, "no-clan");
            return;
        }
        if (member.getRank().isLowerThan(Rank.COLEADER)) {
            send(player, "war.end-leader-only");
            return;
        }
        if (args.length != 2) {
            send(player, "war.end-usage");
            return;
        }
        Faction own = member.getFaction();
        String enemyName = args[1];
        // A name lookup can load the clan from the database, so it runs on the database executor.
        query(player, () -> plugin.getFactionManager().getFaction(enemyName), enemy -> {
            if (enemy == null) {
                send(player, "war.end-unknown", "%clan%", enemyName);
                return;
            }
            if (!isAtWar(own, enemy)) {
                send(player, "war.end-not-at-war", "%clan%", enemy.getName());
                return;
            }
            if (plugin.getWarService() == null) {
                send(player, "error");
                return;
            }
            plugin.getWarService().endMutual(own.getId(), enemy.getId());
            send(player, "war.end-requested", "%clan%", enemy.getName());
        });
    }

    private static boolean isAtWar(Faction a, Faction b) {
        Relation ab = a.getRelation(b.getId());
        Relation ba = b.getRelation(a.getId());
        return (ab != null && ab.getRelationType() == RelationType.ENEMY)
                || (ba != null && ba.getRelationType() == RelationType.ENEMY);
    }

    /** Pure rule shared by the view and the tests: who is ahead of the other side. */
    public static String status(long mine, long theirs) {
        if (mine > theirs) {
            return "leading";
        }
        return mine < theirs ? "trailing" : "tied";
    }

    /** Pages needed for {@code entries} rows. An empty history still has one (empty) page. */
    static int totalPages(int entries) {
        return Math.max(1, (entries + HISTORY_PAGE_SIZE - 1) / HISTORY_PAGE_SIZE);
    }

    /** Brings a requested 1-based page into [1, totalPages]. */
    static int clampPage(int requested, int totalPages) {
        return Math.max(1, Math.min(requested, totalPages));
    }

    /** Parses a user-typed page number. Returns -1 for anything that is not a whole number of at least 1. */
    static int parsePage(String text) {
        try {
            int page = Integer.parseInt(text.trim());
            return page >= 1 ? page : -1;
        } catch (NumberFormatException exception) {
            return -1;
        }
    }

    /** Runs on the database executor: reads the kill tallies for each enemy clan. */
    private List<String> lines(UUID factionId, List<UUID> enemies) {
        List<String> lines = new ArrayList<>();
        if (enemies.isEmpty()) {
            lines.add(message("empty"));
            return lines;
        }
        lines.add(message("header"));
        for (UUID enemyId : enemies) {
            long mine = plugin.getDatabaseProvider().getWarKillDAO().kills(factionId, enemyId);
            long theirs = plugin.getDatabaseProvider().getWarKillDAO().kills(enemyId, factionId);
            Faction enemy = plugin.getFactionManager().getFaction(enemyId);
            String name = enemy != null ? enemy.getDisplayName() : enemyId.toString();
            lines.add(message("line-" + status(mine, theirs), "%enemy%", name,
                    "%mine%", Long.toString(mine), "%theirs%", Long.toString(theirs)));
        }
        return lines;
    }

    /** Runs on the database executor: one page of the clan's finished wars, newest first. */
    private List<String> historyLines(UUID factionId, int requested) {
        WarHistoryDAO dao = plugin.getDatabaseProvider().getWarHistoryDAO();
        int pages = totalPages(dao.count(factionId));
        int page = clampPage(requested, pages);
        List<String> lines = new ArrayList<>();
        List<WarHistoryDAO.Entry> entries = dao.page(factionId, HISTORY_PAGE_SIZE, (page - 1) * HISTORY_PAGE_SIZE);
        if (entries.isEmpty()) {
            lines.add(message("history-empty"));
            return lines;
        }
        lines.add(message("history-header", "%page%", Integer.toString(page), "%pages%", Integer.toString(pages)));
        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm");
        for (WarHistoryDAO.Entry entry : entries) {
            String result;
            if (entry.winnerName == null || entry.winnerName.isEmpty()) {
                result = message("MUTUAL".equals(entry.reason) ? "result-mutual" : "result-draw");
            } else {
                result = message("result-won", "%winner%", entry.winnerName);
            }
            lines.add(message("history-line", "%date%", format.format(new Date(entry.endedAt)),
                    "%attacker%", entry.attackerName, "%defender%", entry.defenderName,
                    "%result%", result,
                    "%kills%", entry.attackerKills + "-" + entry.defenderKills,
                    "%reward%", String.format(Locale.US, "%.2f", entry.reward)));
        }
        return lines;
    }

    private String message(String key, String... replacements) {
        return plugin.getMessages().getText("features.war." + key, replacements);
    }
}
