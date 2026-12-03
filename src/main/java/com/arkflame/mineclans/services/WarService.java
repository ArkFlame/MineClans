package com.arkflame.mineclans.services;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.events.BankTransactionEvent;
import com.arkflame.mineclans.api.events.EventDispatcher;
import com.arkflame.mineclans.api.events.WarDeclaredEvent;
import com.arkflame.mineclans.api.events.WarEndedEvent;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.Relation;
import com.arkflame.mineclans.providers.DatabaseExecutor;
import com.arkflame.mineclans.providers.DatabaseProvider;
import com.arkflame.mineclans.providers.daos.sql.WarDAO;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;
import com.arkflame.mineclans.utils.OrderedLanes;

/**
 * Ends wars and settles their results (war.yml). A war ends in one of three ways: a clan leader
 * ends it with {@code /f war end} (mutual, no reward), a clan reaches {@code win-kills} kills on
 * the other, or {@code duration-hours} pass since the declaration (more kills wins, a tie is a draw).
 *
 * <p>Settling runs in three hops so the bank money moves exactly once and the server thread
 * stays free of database work:
 * <ol>
 * <li>database thread: claim the running war (the row is removed, so only one caller can win the
 * claim), read both kill tallies and the loser bank;</li>
 * <li>server thread: fire the cancellable {@link BankTransactionEvent} for the reward withdrawal;</li>
 * <li>database thread: debit the loser with one conditional statement, credit the winner, write the
 * banklog rows and the history row, and forget the kill tally and the enemy relation;</li>
 * <li>server thread: sync cached balances and relations, fire {@link WarEndedEvent}, tell both clans.</li>
 * </ol>
 */
public final class WarService {
    /** Banklog actor for war payouts: there is no player behind them. */
    static final UUID WAR_ACTOR = new UUID(0L, 0L);
    static final String WAR_ACTOR_NAME = "War";

    private static final long TICKS_PER_MINUTE = 20L * 60L;
    private static final long MILLIS_PER_HOUR = 3_600_000L;

    /** How the reward is taken from the loser bank. */
    public enum RewardMode {
        /** A percentage of the loser's balance. */
        PERCENT,
        /** A fixed amount, capped at what the loser's bank holds. */
        FIXED
    }

    private final MineClans plugin;
    /** Pair keys whose war is being settled right now, so one war never pays out twice. */
    private final Set<String> settling = ConcurrentHashMap.newKeySet();
    /** Last queued declare/forget per clan pair; see {@link #inPairOrder}. */
    private final OrderedLanes<String> lanes = new OrderedLanes<>();
    private ScheduledTaskHandle timer;

    public WarService(MineClans plugin) {
        this.plugin = plugin;
    }

    // ---- pure rules, shared with the tests ----

    /** 1 when the attacker has more kills, -1 when the defender has more, 0 for a draw. */
    public static int winnerSide(long attackerKills, long defenderKills) {
        return Long.compare(attackerKills, defenderKills);
    }

    /** True when a positive kill limit has been reached. A limit of 0 disables the rule. */
    public static boolean killLimitReached(long kills, long limit) {
        return limit > 0 && kills >= limit;
    }

    /** True when a positive duration has passed since the war started. 0 hours disables the timer. */
    public static boolean expired(long startedAt, long now, long durationHours) {
        return durationHours > 0 && now - startedAt >= durationHours * MILLIS_PER_HOUR;
    }

    /**
     * Money moved from the loser bank. PERCENT takes {@code percent} of the balance; FIXED takes
     * {@code fixed}. Either is capped at the balance and never negative.
     */
    public static double rewardAmount(RewardMode mode, double percent, double fixed, double loserBalance) {
        if (!Double.isFinite(loserBalance) || loserBalance <= 0.0) {
            return 0.0;
        }
        double wanted = mode == RewardMode.FIXED ? fixed : loserBalance * percent / 100.0;
        if (!Double.isFinite(wanted) || wanted <= 0.0) {
            return 0.0;
        }
        return Math.min(wanted, loserBalance);
    }

    /** Parses war.yml {@code reward-mode}. Anything unknown falls back to PERCENT. */
    public static RewardMode parseRewardMode(Object raw) {
        if (raw != null && "FIXED".equals(String.valueOf(raw).trim().toUpperCase(Locale.ROOT))) {
            return RewardMode.FIXED;
        }
        return RewardMode.PERCENT;
    }

    // ---- lifecycle ----

    /** Starts the duration timer. Safe when the scheduler is not available. */
    public void register() {
        if (MineClans.scheduler() == null) {
            return;
        }
        timer = MineClans.scheduler().runTaskTimerAsync(this::sweep, TICKS_PER_MINUTE, TICKS_PER_MINUTE);
    }

    public void cancel() {
        if (timer != null) {
            timer.cancel();
            timer = null;
        }
    }

    /** Server thread: a clan declared an enemy. Records the war so the timer and kill limit can see it. */
    public void declare(UUID attackerId, UUID defenderId) {
        if (!enabled()) {
            return;
        }
        long now = System.currentTimeMillis();
        inPairOrder(attackerId, defenderId, () -> writeIfPairLive(attackerId, defenderId,
                () -> plugin.getDatabaseProvider().getWarDAO().start(attackerId, defenderId, now))).exceptionally(error -> {
                    plugin.getLogger().log(Level.WARNING, "MineClans could not record a war start", error);
                    return null;
                });
    }

    /**
     * The one path for a clan declaring an enemy, whichever command or API call made it: starts the war
     * timer and kill limit, sends the webhook and fires {@link WarDeclaredEvent}. Safe from any thread.
     */
    public void declared(Player actor, Faction faction, Faction other) {
        if (plugin.getWebhookService() != null) {
            plugin.getWebhookService().clanWar(faction.getName(), other.getName(),
                    actor == null ? null : actor.getName());
        }
        declare(faction.getId(), other.getId());
        EventDispatcher.fire(new WarDeclaredEvent(actor, faction, other));
    }

    /** Server thread: a war relation was replaced by something else (ally, truce, neutral). Forgets the war. */
    public void forget(UUID first, UUID second) {
        inPairOrder(first, second, () -> {
            plugin.getDatabaseProvider().getWarDAO().removePair(first, second);
            plugin.getDatabaseProvider().getWarKillDAO().clearPair(first, second);
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "MineClans could not forget a war", error);
            return null;
        });
    }

    /** Server thread: a clan was disbanded. Its running wars and kill tallies in either direction go with it. */
    public void forgetFaction(UUID factionId) {
        plugin.getDatabaseExecutor().run(() -> {
            plugin.getDatabaseProvider().getWarDAO().removeFaction(factionId);
            plugin.getDatabaseProvider().getWarKillDAO().removeFaction(factionId);
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "MineClans could not forget a disbanded clan's wars", error);
            return null;
        });
    }

    /** Server thread: {@code /f war end}. Both clans agreed; no winner and no reward. */
    public void endMutual(UUID first, UUID second) {
        plugin.getDatabaseExecutor().run(() -> resolve(first, second, WarEndedEvent.Reason.MUTUAL))
                .exceptionally(error -> {
                    plugin.getLogger().log(Level.WARNING, "MineClans could not end a war", error);
                    return null;
                });
    }

    /** Database thread: called after a war kill was counted. Ends the war when the kill limit is reached. */
    public void afterKill(UUID killerId, UUID victimId) {
        if (!enabled()) {
            return;
        }
        long kills = plugin.getDatabaseProvider().getWarKillDAO().kills(killerId, victimId);
        if (killLimitReached(kills, winKills())) {
            resolve(killerId, victimId, WarEndedEvent.Reason.KILLS);
        }
    }

    /** Timer, asynchronous: ends every war older than duration-hours. */
    private void sweep() {
        long hours = durationHours();
        if (!enabled() || hours <= 0) {
            return;
        }
        plugin.getDatabaseExecutor().run(() -> {
            long now = System.currentTimeMillis();
            for (WarDAO.Row row : plugin.getDatabaseProvider().getWarDAO().startedBefore(now - hours * MILLIS_PER_HOUR)) {
                if (expired(row.startedAt, now, hours)) {
                    resolve(row.attackerId, row.defenderId, WarEndedEvent.Reason.DURATION);
                }
            }
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "MineClans could not check war timers", error);
            return null;
        });
    }

    // ---- settlement ----

    /** Database thread. Claims the war once and computes the result. */
    private void resolve(UUID first, UUID second, WarEndedEvent.Reason reason) {
        String key = pairKey(first, second);
        if (!settling.add(key)) {
            return;
        }
        boolean handedOff = false;
        try {
            WarDAO wars = plugin.getDatabaseProvider().getWarDAO();
            WarDAO.Row row = wars.find(first, second);
            // The war row stays until the payout is written (see finishOnDatabaseThread). If the server stops
            // before the hand-off completes, the row is still there and the next timer pass settles it again.
            if (reason != WarEndedEvent.Reason.MUTUAL && row == null) {
                return; // not a tracked war, or it was already settled
            }
            Faction attacker = plugin.getFactionManager().getFaction(first);
            Faction defender = plugin.getFactionManager().getFaction(second);
            if (attacker == null || defender == null || !atWar(attacker, defender)) {
                // The clan was disbanded or the relation changed since the declaration: nothing to pay, and the
                // stale row must not be picked up again by every timer pass.
                wars.removePair(first, second);
                return;
            }
            long attackerKills = plugin.getDatabaseProvider().getWarKillDAO().kills(first, second);
            long defenderKills = plugin.getDatabaseProvider().getWarKillDAO().kills(second, first);
            int side = reason == WarEndedEvent.Reason.MUTUAL ? 0 : winnerSide(attackerKills, defenderKills);
            Settlement settlement = new Settlement();
            settlement.key = key;
            settlement.attacker = attacker;
            settlement.defender = defender;
            settlement.reason = reason;
            settlement.attackerKills = attackerKills;
            settlement.defenderKills = defenderKills;
            settlement.startedAt = row != null ? row.startedAt : System.currentTimeMillis();
            settlement.endedAt = System.currentTimeMillis();
            settlement.warId = settlementId(first, second, settlement.startedAt);
            boolean alreadyPaid = plugin.getDatabaseProvider().getWarHistoryDAO().exists(settlement.warId);
            if (side != 0) {
                settlement.winner = side > 0 ? attacker : defender;
                settlement.loser = side > 0 ? defender : attacker;
                if (!alreadyPaid) {
                    // The reward is a share of the stored balance, not the cached copy, which can lag a deposit
                    // or a withdrawal. finishOnDatabaseThread still debits with a conditional statement.
                    double storedLoserBalance = plugin.getDatabaseProvider().getFactionDAO()
                            .loadBalance(settlement.loser.getId());
                    settlement.reward = rewardAmount(rewardMode(), rewardPercent(), rewardFixed(), storedLoserBalance);
                }
            }
            handOffReleasingOnRefusal(settling, key, () -> MineClans.runSync(() -> chargeOnServerThread(settlement)));
            handedOff = true;
        } finally {
            if (!handedOff) {
                settling.remove(key);
            }
        }
    }

    /**
     * Schedules the server-thread stage. If the scheduler refuses it synchronously the settling key is released
     * before the refusal propagates; otherwise the later stage owns the release. Previously the key was marked as
     * handed off before the call, so a refusal left the war pair settling until restart.
     */
    static void handOffReleasingOnRefusal(Set<String> settling, String key, Runnable schedule) {
        try {
            schedule.run();
        } catch (RuntimeException refused) {
            settling.remove(key);
            throw refused;
        }
    }

    /** Server thread: the reward withdrawal can be cancelled by listeners, as any bank transaction. */
    private void chargeOnServerThread(Settlement settlement) {
        try {
            if (settlement.reward > 0 && EventDispatcher.fireCancellable(new BankTransactionEvent(null,
                    settlement.loser, BankTransactionEvent.Action.WITHDRAW, settlement.reward))) {
                settlement.reward = 0;
            }
            // Payouts and history rows are clan writes: when either clan is being disbanded they are skipped.
            plugin.getDatabaseExecutor().supply(() -> writeIfPairLive(settlement.attacker.getId(),
                    settlement.defender.getId(), () -> finishOnDatabaseThread(settlement))).whenComplete((admitted, error) -> {
                Announcement decision = decideAnnouncement(admitted, error);
                if (decision == Announcement.ANNOUNCE) {
                    MineClans.runSync(() -> announceOnServerThread(settlement));
                    return;
                }
                // Nothing was paid or recorded, so there is nothing to announce. Log once and let a later pass retry.
                settling.remove(settlement.key);
                if (decision == Announcement.SKIP_FAILED) {
                    plugin.getLogger().log(Level.WARNING, "MineClans could not settle a war", error);
                } else {
                    plugin.getLogger().warning("MineClans did not announce a war result for " + settlement.key
                            + ": a clan is being disbanded, so its payout and history were not written");
                }
            });
        } catch (RuntimeException error) {
            settling.remove(settlement.key);
            throw error;
        }
    }

    /** Database thread: moves the money, writes the logs and history, and clears the war state. */
    private void finishOnDatabaseThread(Settlement settlement) {
        DatabaseProvider database = plugin.getDatabaseProvider();
        UUID attackerId = settlement.attacker.getId();
        UUID defenderId = settlement.defender.getId();
        // Retry-safe: a settlement whose history row exists was already paid (for example the stop came after
        // the payout but before the war row was removed). Pay nothing again, only finish the cleanup.
        boolean alreadyPaid = database.getWarHistoryDAO().exists(settlement.warId);
        if (alreadyPaid) {
            settlement.reward = 0;
        }
        if (settlement.winner != null && !alreadyPaid) {
            UUID loserId = settlement.loser.getId();
            UUID winnerId = settlement.winner.getId();
            if (settlement.reward > 0 && !database.getFactionDAO().debitIfEnough(loserId, settlement.reward)) {
                settlement.reward = 0; // the loser bank emptied since the claim: nothing moves
            }
            if (settlement.reward > 0) {
                try {
                    database.getFactionDAO().addToBalance(winnerId, settlement.reward);
                } catch (RuntimeException error) {
                    database.getFactionDAO().addToBalance(loserId, settlement.reward); // roll the debit back
                    throw error;
                }
                if (plugin.getConfigService() != null && plugin.getConfigService().isEnabled("banklog")) {
                    long now = settlement.endedAt;
                    database.getBankLogDAO().insert(loserId, WAR_ACTOR, WAR_ACTOR_NAME, "war-loss",
                            settlement.reward, now);
                    database.getBankLogDAO().insert(winnerId, WAR_ACTOR, WAR_ACTOR_NAME, "war-payout",
                            settlement.reward, now);
                }
            }
        }
        database.getWarKillDAO().clearPair(attackerId, defenderId);
        for (Faction[] pair : new Faction[][] { { settlement.attacker, settlement.defender },
                { settlement.defender, settlement.attacker } }) {
            if (relationIs(pair[0], pair[1], RelationType.ENEMY)) {
                database.getRelationsDAO().insertOrUpdateRelation(pair[0].getId(), pair[1].getId(),
                        RelationType.NEUTRAL.name());
            }
        }
        if (!alreadyPaid) {
            database.getWarHistoryDAO().insert(settlement.warId, attackerId.toString(),
                    settlement.attacker.getName(), defenderId.toString(), settlement.defender.getName(),
                    settlement.winner == null ? "" : settlement.winner.getId().toString(),
                    settlement.winner == null ? "" : settlement.winner.getName(),
                    settlement.reason.name(), settlement.attackerKills, settlement.defenderKills,
                    settlement.reward, settlement.startedAt, settlement.endedAt);
        }
        // Last step: only now is the running war gone, so a stop earlier in this method keeps it for a retry.
        database.getWarDAO().removePair(attackerId, defenderId);
    }

    /**
     * Stable id of one war (pair plus start time). The history row carries it as its primary key, so
     * a settlement that was already written is recognised after a restart and never paid twice.
     */
    static String settlementId(UUID first, UUID second, long startedAt) {
        return UUID.nameUUIDFromBytes((pairKey(first, second) + "@" + startedAt).getBytes(StandardCharsets.UTF_8))
                .toString();
    }

    /** Server thread: cached balances and relations follow the database, then listeners and clans hear about it. */
    private void announceOnServerThread(Settlement settlement) {
        try {
            if (settlement.winner != null && settlement.reward > 0) {
                adjustCachedBalance(settlement.loser, -settlement.reward);
                adjustCachedBalance(settlement.winner, settlement.reward);
            }
            for (Faction[] pair : new Faction[][] { { settlement.attacker, settlement.defender },
                    { settlement.defender, settlement.attacker } }) {
                if (relationIs(pair[0], pair[1], RelationType.ENEMY)) {
                    pair[0].setRelation(pair[1].getId(),
                            new Relation(pair[0].getId(), pair[1].getId(), RelationType.NEUTRAL.name()));
                    plugin.getRedisProvider().updateRelation(pair[0].getId(), pair[1].getId(), RelationType.NEUTRAL);
                }
            }
            EventDispatcher.fire(new WarEndedEvent(settlement.attacker, settlement.defender, settlement.winner,
                    settlement.loser, settlement.reason, settlement.attackerKills, settlement.defenderKills,
                    settlement.reward));
            tellClans(settlement);
        } finally {
            settling.remove(settlement.key);
        }
    }

    private void tellClans(Settlement settlement) {
        String attacker = settlement.attacker.getName();
        String defender = settlement.defender.getName();
        String reward = String.format(Locale.US, "%.2f", settlement.reward);
        String text;
        if (settlement.winner == null) {
            if (settlement.reason == WarEndedEvent.Reason.MUTUAL) {
                settlement.attacker.sendMessage(message("ended-mutual", "%enemy%", defender));
                settlement.defender.sendMessage(message("ended-mutual", "%enemy%", attacker));
                return;
            }
            text = message("ended-draw", "%attacker%", attacker, "%defender%", defender,
                    "%attacker_kills%", Long.toString(settlement.attackerKills),
                    "%defender_kills%", Long.toString(settlement.defenderKills));
        } else {
            String reason = message(settlement.reason == WarEndedEvent.Reason.KILLS
                    ? "reason-kills" : "reason-duration");
            text = message("ended-won", "%winner%", settlement.winner.getName(), "%loser%",
                    settlement.loser.getName(), "%reason%", reason, "%reward%", reward);
        }
        settlement.attacker.sendMessage(text);
        settlement.defender.sendMessage(text);
    }

    private void adjustCachedBalance(Faction faction, double delta) {
        Faction cached = plugin.getFactionManager().getFactionIfCached(faction.getId());
        if (cached == null) {
            return;
        }
        synchronized (cached) {
            cached.setBalance(cached.getBalance() + delta);
        }
    }

    private boolean atWar(Faction a, Faction b) {
        return relationIs(a, b, RelationType.ENEMY) || relationIs(b, a, RelationType.ENEMY);
    }

    private static boolean relationIs(Faction from, Faction to, RelationType type) {
        Relation relation = from.getRelation(to.getId());
        return relation != null && relation.getRelationType() == type;
    }

    /**
     * Queues a write for one clan pair behind the previous write for that pair. The database executor has two
     * threads, so without this a war start and the removal that followed it could run in reverse, and the war
     * would never be tracked (or would keep a stale start time).
     */
    private CompletableFuture<Void> inPairOrder(UUID first, UUID second, DatabaseExecutor.CheckedRunnable task) {
        return lanes.submit(pairKey(first, second), () -> plugin.getDatabaseExecutor().run(task));
    }

    /**
     * Runs a write that belongs to both clans only while neither is being disbanded. Returns true only when the
     * write was admitted and ran to completion; a skipped write returns false.
     */
    private boolean writeIfPairLive(UUID first, UUID second, Runnable write) {
        DisbandTombstones tombstones = plugin.getDisbandTombstones();
        boolean[] admitted = {false};
        tombstones.writeIfLive(first, () -> admitted[0] = tombstones.writeIfLive(second, write));
        return admitted[0];
    }

    /** What to do with a settlement once its payout and history writes have finished. */
    enum Announcement {
        ANNOUNCE,
        SKIP_NOT_ADMITTED,
        SKIP_FAILED
    }

    /**
     * Announces a war result only when its payout and history writes were admitted and completed. A write skipped
     * because a clan is disbanding, or a write that failed, leaves the state unchanged, so nothing is announced.
     *
     * @param admitted whether the guarded writes ran (null when the write did not complete)
     * @param error    the failure of the write, or null
     */
    static Announcement decideAnnouncement(Boolean admitted, Throwable error) {
        if (error != null) {
            return Announcement.SKIP_FAILED;
        }
        if (admitted == null || !admitted) {
            return Announcement.SKIP_NOT_ADMITTED;
        }
        return Announcement.ANNOUNCE;
    }

    private static String pairKey(UUID first, UUID second) {
        String a = first.toString();
        String b = second.toString();
        return a.compareTo(b) <= 0 ? a + "|" + b : b + "|" + a;
    }

    private boolean enabled() {
        return plugin.getConfigService() != null && plugin.getConfigService().isEnabled("war");
    }

    private int winKills() {
        return plugin.getConfigService().getInt("war", "win-kills", 0);
    }

    private long durationHours() {
        return plugin.getConfigService().getLong("war", "duration-hours", 0L);
    }

    private RewardMode rewardMode() {
        return parseRewardMode(plugin.getConfigService().get("war", "reward-mode"));
    }

    private double rewardPercent() {
        return plugin.getConfigService().getDouble("war", "reward-percent", 0.0);
    }

    private double rewardFixed() {
        return plugin.getConfigService().getDouble("war", "reward-fixed", 0.0);
    }

    private String message(String key, String... replacements) {
        return plugin.getMessages().getText("features.war." + key, replacements);
    }

    /** Everything one settlement needs, carried across the three hops. */
    private static final class Settlement {
        String key;
        String warId;
        Faction attacker;
        Faction defender;
        Faction winner;
        Faction loser;
        WarEndedEvent.Reason reason;
        long attackerKills;
        long defenderKills;
        long startedAt;
        long endedAt;
        double reward;
    }
}
