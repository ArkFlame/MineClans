package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.utils.AmountParser;
import com.arkflame.mineclans.features.AchievementRewards.Tier;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.daos.sql.ClanAchievementDAO;
import com.arkflame.mineclans.scheduler.EconomyThread;

import net.milkbowl.vault.economy.Economy;

/**
 * Grants achievement rewards once per clan and remembers the title each clan has earned.
 * <p>
 * {@link #grantDue} runs on the database lane: it reads the clan numbers, inserts each newly reached tier with an
 * insert-if-absent and refreshes the title cache. {@link #announce} runs after the grant and hops to the right
 * threads: money on the economy thread, console commands and chat on each member's own thread. Rewards are off
 * unless {@code rewards.enabled} is true; titles are kept from whatever grants exist.
 */
public final class AchievementRewardService {
    static final String FEATURE = "achievements";

    /** Change-driven evaluation runs at most once per clan per this window. */
    static final long EVALUATION_WINDOW_MILLIS = 5000L;

    private final MineClans plugin;
    private final ClanTitleCache titles = new ClanTitleCache();
    private final AchievementEvaluationDebouncer debouncer = new AchievementEvaluationDebouncer(
            EVALUATION_WINDOW_MILLIS);
    private AchievementEvaluationTimer timer;
    private volatile boolean stopped;

    public AchievementRewardService(MineClans plugin) {
        this.plugin = plugin;
    }

    /**
     * Trailing runs go through the server's scheduler provider (Folia-safe), not a thread of ours. They only re-queue
     * the work onto the database lane after the delay.
     */
    private synchronized AchievementEvaluationTimer timer() {
        if (timer == null) {
            timer = new AchievementEvaluationTimer((task, delayTicks) ->
                    plugin.getSchedulerProvider().runTaskLaterAsync(task, delayTicks));
        }
        return timer;
    }

    /** Plugin disable: cancels pending trailing runs and refuses new evaluations. Safe to call more than once. */
    public void shutdown() {
        stopped = true;
        AchievementEvaluationTimer current;
        synchronized (this) {
            current = timer;
        }
        if (current != null) {
            current.stop();
        }
    }

    /** The title a clan has earned, or null. Read from memory, so it is safe on any thread. */
    public String titleOf(UUID clanId) {
        return titles.get(clanId);
    }

    /**
     * Starts loading the clan's title on the database lane, once. Never blocks: the caller gets the cached value
     * now (possibly null) and the next request sees the loaded title. Safe to call from the placeholder thread.
     */
    public void requestTitle(UUID clanId) {
        if (titles.isLoaded(clanId)) {
            return;
        }
        long generation = titles.startLoad(clanId);
        if (generation < 0L) {
            return;
        }
        plugin.getDatabaseExecutor().run(() -> refreshTitle(clanId, generation)).exceptionally(error -> {
            titles.abortLoad(clanId, generation);
            plugin.getLogger().log(Level.WARNING, "MineClans could not load an achievement title", error);
            return null;
        });
    }

    /**
     * Reads the clan's granted tiers and sets its title. Call on the database lane (the /f info view does this
     * before it builds its text), so the title is right without a prior /f achievements read.
     */
    public void refreshTitle(UUID clanId) {
        refreshTitle(clanId, titles.generation(clanId));
    }

    /** As {@link #refreshTitle(UUID)}, but ignored when the clan was disbanded after {@code generation} was taken. */
    private void refreshTitle(UUID clanId, long generation) {
        ClanAchievementDAO dao = plugin.getDatabaseProvider().getClanAchievementDAO();
        titles.finishLoad(clanId, generation, AchievementRewards.titleFor(configuredTracks(), dao.granted(clanId)));
    }

    /** Drops a disbanded clan's title. Its grants are removed by the database purge. */
    public void forget(UUID clanId) {
        titles.forget(clanId);
    }

    public boolean rewardsEnabled() {
        return plugin.getConfigService().getBoolean(FEATURE, "rewards.enabled", false);
    }

    /**
     * Grants every tier the clan has reached and not yet been granted, then refreshes the title. Call on the
     * database lane. Returns the tiers granted by this call, empty when rewards are off.
     */
    public List<Tier> grantDue(Faction faction) {
        UUID clanId = faction.getId();
        long generation = titles.generation(clanId);
        Map<String, List<Tier>> tracks = configuredTracks();
        ClanAchievementDAO dao = plugin.getDatabaseProvider().getClanAchievementDAO();
        List<Tier> granted = new ArrayList<>();
        if (rewardsEnabled()) {
            LiveClanStats stats = new LiveClanStats(plugin);
            stats.remember(faction);
            Map<String, Long> values = values(stats, clanId);
            granted.addAll(AchievementRewards.grantNew(dao, clanId, AchievementRewards.due(tracks, values),
                    System.currentTimeMillis()));
        }
        titles.put(clanId, generation, AchievementRewards.titleFor(tracks, dao.granted(clanId)));
        return granted;
    }

    /**
     * Asks for a debounced evaluation of the clan after a change (kill, level, claim, join, leave). Safe from any
     * thread and never blocks: at most one run per clan per {@link #EVALUATION_WINDOW_MILLIS}, on the database lane.
     * Does nothing when rewards are off.
     */
    public void scheduleEvaluation(UUID clanId) {
        if (stopped || !rewardsEnabled()) {
            return;
        }
        long delay = debouncer.request(clanId, System.currentTimeMillis());
        if (delay < 0) {
            return;
        }
        if (delay == 0) {
            submitEvaluation(clanId);
        } else {
            timer().schedule(clanId, delay, () -> submitEvaluation(clanId));
        }
    }

    /** Static entry for the clan event paths, which do not hold the plugin. Silent when the plugin is not running. */
    public static void clanChanged(UUID clanId) {
        MineClans plugin = MineClans.getInstance();
        if (plugin != null) {
            plugin.getAchievementRewards().scheduleEvaluation(clanId);
        }
    }

    private void submitEvaluation(UUID clanId) {
        plugin.getDatabaseExecutor().run(() -> evaluateOnLane(clanId)).exceptionally(error -> {
            debouncer.cancel(clanId);
            plugin.getLogger().log(Level.WARNING, "MineClans could not evaluate achievement rewards", error);
            return null;
        });
    }

    /**
     * Database lane. Reads the clan's numbers, skips when the reached tiers are the same as the last evaluation, and
     * otherwise grants the new tiers and refreshes the title. A clan that is not cached (not loaded) is skipped.
     */
    void evaluateOnLane(UUID clanId) {
        long now = System.currentTimeMillis();
        long generation = titles.generation(clanId);
        debouncer.started(clanId, now);
        if (!rewardsEnabled()) {
            return;
        }
        Faction faction = plugin.getFactionManager().getFactionIfCached(clanId);
        if (faction == null) {
            return;
        }
        Map<String, List<Tier>> tracks = configuredTracks();
        LiveClanStats stats = new LiveClanStats(plugin);
        stats.remember(faction);
        List<Tier> due = AchievementRewards.due(tracks, values(stats, clanId));
        List<Tier> granted = settle(debouncer, plugin.getDatabaseProvider().getClanAchievementDAO(), clanId, due,
                now);
        if (granted == null) {
            return;
        }
        refreshTitle(clanId, generation);
        announce(faction, granted);
    }

    /**
     * Database lane. Grants the due tiers unless the reached set equals the last one that was settled, in which case it
     * returns null. A failed grant write throws and leaves the set unremembered, so the next evaluation retries it.
     */
    static List<Tier> settle(AchievementEvaluationDebouncer debouncer, ClanAchievementDAO dao, UUID clanId,
            List<Tier> due, long now) {
        Set<String> reached = new HashSet<>();
        for (Tier tier : due) {
            reached.add(tier.key());
        }
        if (!debouncer.differs(clanId, reached)) {
            return null;
        }
        List<Tier> granted = AchievementRewards.grantNew(dao, clanId, due, now);
        debouncer.remember(clanId, reached);
        return granted;
    }

    /** Pays money, runs reward commands and tells the online members about each newly granted tier. */
    public void announce(Faction faction, List<Tier> granted) {
        if (granted.isEmpty()) {
            return;
        }
        // Called from the database lane. Player and member lookups need the server thread, so the delivery hops there.
        MineClans.runSync(() -> deliver(faction, granted));
    }

    private void deliver(Faction faction, List<Tier> granted) {
        for (Tier tier : granted) {
            List<Player> online = onlineMembers(faction);
            if (online.isEmpty()) {
                continue;
            }
            payMoney(online, tier);
            runCommands(online, faction, tier);
            String reached = text("granted", "%clan%", faction.getDisplayName(),
                    "%track%", text("track-" + tier.track), "%threshold%", Integer.toString(tier.threshold));
            String earned = tier.title == null ? null : text("title", "%title%", tier.title);
            for (Player player : online) {
                MineClans.runForEntity(player, () -> {
                    if (player.isOnline()) {
                        player.sendMessage(reached);
                        if (earned != null) {
                            player.sendMessage(earned);
                        }
                    }
                });
            }
        }
    }

    /** Grants and announces in one step, for callers that are not already on the database lane. */
    public CompletableFuture<Void> evaluate(Faction faction) {
        if (!rewardsEnabled()) {
            return CompletableFuture.completedFuture(null);
        }
        return plugin.getDatabaseExecutor().supply(() -> grantDue(faction)).thenAccept(granted -> {
            announce(faction, granted);
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "MineClans could not evaluate achievement rewards", error);
            return null;
        });
    }

    /** Every configured track's tiers, cleaned. Tracks that are missing or not lists are left out. */
    Map<String, List<Tier>> configuredTracks() {
        Map<String, List<Tier>> tracks = new HashMap<>();
        for (String track : AchievementReport.TRACKS) {
            Object raw = plugin.getConfigService().get(FEATURE, track);
            if (raw instanceof List) {
                tracks.put(track, AchievementRewards.parseTrack(track, (List<?>) raw));
            }
        }
        return tracks;
    }

    private static Map<String, Long> values(ClanStatsSource stats, UUID clanId) {
        Map<String, Long> values = new HashMap<>();
        for (String track : AchievementReport.TRACKS) {
            values.put(track, AchievementReport.value(stats, clanId, track));
        }
        return values;
    }

    private List<Player> onlineMembers(Faction faction) {
        List<Player> online = new ArrayList<>();
        for (UUID memberId : faction.getMembers()) {
            Player player = Bukkit.getPlayer(memberId);
            if (player != null) {
                online.add(player);
            }
        }
        return online;
    }

    private void payMoney(List<Player> online, Tier tier) {
        // Checked again here, before any deposit: a NaN, infinite or negative amount is never paid.
        if (!AmountParser.isRewardAmount(tier.money) || !plugin.isVaultHooked()) {
            return;
        }
        // Called on the server thread (deliver), so the online check happens there; the economy thread gets the fixed
        // list. Non-blocking, like the clan event payout: a Vault provider is not thread-safe, so the call hops first.
        List<Player> paying = AchievementRewards.onlineOf(online, Player::isOnline);
        EconomyThread.server().call(() -> {
            Economy economy = plugin.getVaultEconomy();
            if (economy != null) {
                for (Player player : paying) {
                    economy.depositPlayer(player, tier.money);
                }
            }
            return null;
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "MineClans could not pay an achievement reward", error);
            return null;
        });
    }

    private void runCommands(List<Player> online, Faction faction, Tier tier) {
        // online is never empty here (announce skips empty lists). A command that names %player% runs for every
        // online member; one without it runs once, for the first member, instead of once per member.
        for (String command : tier.commands) {
            List<Player> targets = AchievementRewards.perPlayer(command) ? online : online.subList(0, 1);
            for (Player player : targets) {
                MineClans.runForEntity(player, () -> {
                    if (player.isOnline()) {
                        Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                                AchievementRewards.command(command, player.getName(), faction.getDisplayName()));
                    }
                });
            }
        }
    }

    private String text(String key, String... replacements) {
        return plugin.getMessages().getText("features.achievements." + key, replacements);
    }
}
