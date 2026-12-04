package com.arkflame.mineclans.features;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.utils.RefreshingCache;

public final class LeaderboardFeature extends FeatureCommand {
    private static final int PAGE_SIZE = 10;
    /** The TASKS sort: clans ranked by completed tasks. Its pages are cached like the score sorts. */
    static final String TASKS = "tasks";
    /** Scores may lag by this long; a page is never older than this when served. */
    static final long TTL_MILLIS = TimeUnit.SECONDS.toMillis(30);
    /** Each key is one (sort, page) pair; the cap bounds memory regardless of how many pages players request. */
    static final int MAX_CACHED_PAGES = 64;
    /** Shared by every instance so a rename can clear the pages that hold the old clan name. */
    private static final RefreshingCache<String, List<String[]>> cache =
            new RefreshingCache<>(TTL_MILLIS, MAX_CACHED_PAGES, System::currentTimeMillis);

    /** Drops every cached leaderboard page, so the next request reads the names as they are now. */
    public static void invalidateCache() {
        cache.clear();
    }

    public LeaderboardFeature(MineClans plugin) {
        super(plugin, "top", "leaderboard");
    }

    static int offset(String page) {
        try {
            int number = Integer.parseInt(page);
            return number >= 1 && number <= 1000 ? (number - 1) * PAGE_SIZE : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    @Override
    public void execute(Player player, String[] args) {
        String sort = "score";
        String page = null;
        if (args.length == 1) {
            if (isSort(args[0])) {
                sort = args[0].toLowerCase(java.util.Locale.ROOT);
            } else {
                page = args[0];
            }
        } else if (args.length == 2) {
            sort = args[0].toLowerCase(java.util.Locale.ROOT);
            page = args[1];
            if (!isSort(sort)) {
                send(player, "leaderboard.usage");
                return;
            }
        } else if (args.length > 2) {
            send(player, "leaderboard.usage");
            return;
        }
        int start = page == null ? 0 : offset(page);
        if (start < 0) {
            send(player, "leaderboard.usage");
            return;
        }
        final String type = sort;
        // Served from the TTL cache; the DB query runs on the database executor, never on this thread.
        CompletableFuture<List<String[]>> result = cache.get(type + ':' + start, () -> fetch(type, start),
                work -> plugin.getDatabaseExecutor().supply(work));
        result.whenComplete((entries, error) -> MineClans.runForEntity(player, () -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "MineClans leaderboard operation failed", error);
                send(player, "error");
                return;
            }
            if (entries.isEmpty()) {
                send(player, "leaderboard.empty");
                return;
            }
            send(player, "leaderboard.header", "%page%", Integer.toString(start / PAGE_SIZE + 1),
                    "%type%", type);
            int rank = start;
            for (String[] entry : entries) {
                if (TASKS.equals(type)) {
                    send(player, "leaderboard.tasks-row", "%rank%", Integer.toString(++rank),
                            "%clan%", entry[0], "%tasks%", entry[1], "%wins%", entry[2]);
                } else {
                    send(player, "leaderboard.row", "%rank%", Integer.toString(++rank),
                            "%clan%", entry[0], "%score%", entry[1], "%kills%", entry[2]);
                }
            }
        }));
    }

    /** Runs on the database lane, once per cached page. Tasks come from the task table; the rest from the score table. */
    private List<String[]> fetch(String type, int start) {
        if (TASKS.equals(type)) {
            return plugin.getDatabaseProvider().getClanTaskDAO().top(PAGE_SIZE, start);
        }
        return plugin.getDatabaseProvider().getScoreDAO().getTop(type, PAGE_SIZE, start);
    }

    /** The sort keys {@code /f top} accepts. */
    static boolean isSort(String word) {
        return "power".equalsIgnoreCase(word) || "kills".equalsIgnoreCase(word) || "balance".equalsIgnoreCase(word)
                || "score".equalsIgnoreCase(word) || TASKS.equalsIgnoreCase(word);
    }

    @Override
    public List<String> complete(Player player, String[] args) {
        if (args.length == 1) {
            return Arrays.asList("power", "kills", "balance", TASKS, "1", "2", "3");
        }
        return args.length == 2 ? Arrays.asList("1", "2", "3") : Collections.emptyList();
    }
}
