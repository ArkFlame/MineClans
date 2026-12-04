package com.arkflame.mineclans.events;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

import net.milkbowl.vault.economy.Economy;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.EventObjectiveType;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.scheduler.EconomyThread;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.utils.Titles;
import com.arkflame.mineclans.utils.Materials;
import com.arkflame.mineclans.utils.MelodyUtil;
import com.arkflame.mineclans.utils.MelodyUtil.Melody;

public final class ClanEvent {
    // Container of static information
    private final EventConfig config;

    // Current objectives and scores
    private Map<EventObjectiveType, EventObjective> objectives = new ConcurrentHashMap<>();

    // Is the current event active?
    private final AtomicBoolean isActive = new AtomicBoolean(false);

    // Clans that scored in the current run, and an id for that run, for the clan task counter.
    private final java.util.Set<java.util.UUID> participants = ConcurrentHashMap.newKeySet();
    private volatile String runKey = "0";

    // Bloodbath kill state (unused for other event types).
    private final BloodbathRules.Tally bloodbathTally = new BloodbathRules.Tally();
    private final Map<String, Faction> bloodbathClans = new ConcurrentHashMap<>();
    private final Map<String, Long> bloodbathLastKill = new ConcurrentHashMap<>();
    /** Minimum gap between two kill-feed lines of one Bloodbath, so a brawl does not flood the chat. */
    static final long KILL_FEED_GAP_MILLIS = 3000L;
    private volatile BloodbathRules.KillFeedThrottle bloodbathFeed = new BloodbathRules.KillFeedThrottle(
            KILL_FEED_GAP_MILLIS);

    public ClanEvent(EventConfig config) {
        addObjectives(EventObjective.fromConfig(config));
        this.config = config;
    }

    public void onFactionKill(FactionPlayer player) {
        increaseScore(EventObjectiveType.FACTION_KILL, player.getFaction());
    }

    public void onBlockBreak(Block block, FactionPlayer player) {
        Material type = block.getType();
        if (Materials.is(type, "DIAMOND_ORE")) {
            increaseScore(EventObjectiveType.DIAMOND_MINE, player.getFaction());
        }
        if (Materials.is(type, "OAK_LOG", "LOG")) {
            increaseScore(EventObjectiveType.WOOD_MINE, player.getFaction());
        }
        if (isHarvestableCrop(type)) {
            onCropHarvest(player, 1);
        }
        increaseScore(EventObjectiveType.BLOCK_MINE, player.getFaction());
    }

    private boolean isHarvestableCrop(Material type) {
        // Add all harvestable crop materials here
        return type == Materials.get("WHEAT") || type == Materials.get("POTATOES") || type == Materials.get("CARROTS")
                || type == Materials.get("BEETROOTS");
    }

    public void onMonsterKill(FactionPlayer player) {
        increaseScore(EventObjectiveType.MOB_KILL, player.getFaction());
    }

    public void onCropHarvest(FactionPlayer player, int amount) {
        increaseScore(EventObjectiveType.CROP_HARVEST, player.getFaction(), amount);
    }

    public void onWoodcuttingChallenge(FactionPlayer player, int amount) {
        increaseScore(EventObjectiveType.WOOD_MINE, player.getFaction(), amount);
    }

    public void onFishingFrenzy(FactionPlayer player, int amount) {
        increaseScore(EventObjectiveType.FISHING, player.getFaction(), amount);
    }

    public void onObjectiveChange(EventObjective objective, Faction faction) {
        if (objective.isCompleted(faction)) {
            if (hasCompletedObjectives(faction)) {
                finish(faction);
            }
        }
    }

    public boolean hasCompletedObjectives(Faction faction) {
        for (EventObjective objective2 : objectives.values()) {
            if (!objective2.isCompleted(faction)) {
                return false;
            }
        }

        return true;
    }

    public void resetScores() {
        for (EventObjective objective : objectives.values()) {
            objective.resetScores();
        }
    }

    public void increaseScore(EventObjectiveType eventObjectiveType, Faction faction, int points) {
        if (faction == null)
            return;
        if (points == 0)
            return;
        EventObjective objective = objectives.get(eventObjectiveType);
        if (objective == null)
            return;
        participants.add(faction.getId());
        objective.increaseScore(faction, points);
        // Notify players with a subtitle of progress
        onObjectiveChange(objective, faction);
    }

    public void increaseScore(EventObjectiveType eventObjectiveType, Faction faction) {
        increaseScore(eventObjectiveType, faction, 1);
    }

    public int getScore(EventObjectiveType eventObjectiveType, Faction faction) {
        if (faction == null)
            return 0;
        EventObjective objective = objectives.get(eventObjectiveType);
        if (objective == null)
            return 0;
        return objective.getScore(faction);
    }

    public void addObjective(EventObjective objective) {
        this.objectives.put(objective.getType(), objective);
    }

    public void addObjectives(EventObjective... objectives) {
        for (int i = 0; i < objectives.length; i++) {
            addObjective(objectives[i]);
        }
    }

    public void startEvent() {
        this.isActive.set(true);
        participants.clear();
        runKey = Long.toString(System.currentTimeMillis());
        resetBloodbath();

        for (Player player : Bukkit.getOnlinePlayers()) {
            MineClans.runForEntity(player, () -> {
                ConfigWrapper messages = MineClans.getInstance().getMessages(player);
                Titles.sendTitle(player, messages.getText("event.start.title"),
                        messages.getText("event.start.subtitle", "%description%", getConfig().getDescription()),
                        10, 70, 10);
            });
        }
        MelodyUtil.playMelody(MineClans.getInstance(), Melody.EVENT_START_MELODY);
    }

    public void finish(Faction winner) {
        if (claimEnd()) {
            if (winner == null) {
                winner = resolveBloodbathWinner();
            }
            MineClans.getInstance().getTaskService().recordEvent(getName(), runKey,
                    winner == null ? null : winner.getId(), participants, scoresByClan());
            if (winner != null) {
                rewardWinnerFaction(winner);
            }

            String winnerName = winner == null ? null : winner.getName();
            if (winner == null && isBloodbath()) {
                announceBloodbathWithoutWinner();
            } else if (isBloodbath()) {
                announceBloodbathSummary();
            }
            for (Player player : Bukkit.getOnlinePlayers()) {
                MineClans.runForEntity(player, () -> {
                    ConfigWrapper messages = MineClans.getInstance().getMessages(player);
                    if (winnerName == null && isBloodbath()) {
                        Titles.sendTitle(player, messages.getText("event.bloodbath.no-winner.title"),
                                messages.getText("event.bloodbath.no-winner.subtitle"), 10, 70, 20);
                        return;
                    }
                    Titles.sendTitle(player, messages.getText("event.end.title"),
                            messages.getText("event.end.subtitle", "%winnerName%",
                                    winnerName == null ? messages.getText("event.end.default_winner") : winnerName),
                            10, 70, 20);
                });
            }
            MelodyUtil.playMelody(MineClans.getInstance(), Melody.EVENT_END_MELODY);
        }
    }

    private void rewardWinnerFaction(Faction winnerFaction) {
        List<Player> online = new ArrayList<>();
        for (UUID uuid : winnerFaction.getMembers()) {
            FactionPlayer factionPlayer = MineClans.getInstance().getAPI().getFactionPlayer(uuid);
            if (factionPlayer == null) {
                continue;
            }
            Player player = factionPlayer.getPlayer();
            if (player != null && player.isOnline()) {
                online.add(player);
            }
        }
        if (online.isEmpty()) {
            return;
        }

        // One server-thread hop pays the whole winning faction. A hop per member would queue each Vault call behind
        // every other region's call on the global thread (EconomyHopCompositionTest: most hop time is that wait).
        double reward = config.getDeposit();
        if (reward > 0 && MineClans.getInstance().isVaultHooked()) {
            // Non-blocking: finish() can run on a region thread (a kill or objective), and the global thread may be
            // waiting on that region. The payout is fire-and-forget; its failure is logged.
            EconomyThread.server().call(() -> {
                Economy economy = MineClans.getInstance().getVaultEconomy();
                if (economy != null) {
                    for (Player player : online) {
                        if (player.isOnline()) {
                            economy.depositPlayer(player, reward);
                        }
                    }
                }
                return null;
            }).exceptionally(error -> {
                MineClans.getInstance().getLogger().log(java.util.logging.Level.WARNING,
                        "MineClans could not pay the event reward", error);
                return null;
            });
        }

        // Reward commands still run per player on that player's own thread.
        for (Player player : online) {
            MineClans.runForEntity(player, () -> {
                if (!player.isOnline()) {
                    return;
                }
                for (String command : config.getCommands()) {
                    String formattedCommand = command.replace("{player}", player.getName());
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), formattedCommand);
                }
            });
        }
    }

    public boolean isBloodbath() {
        return config.isBloodbath();
    }

    /** True for a base-reveal preset: enemy clan homes are hinted to players while the event is active. */
    public boolean isBaseReveal() {
        return config.isBaseReveal();
    }

    /** Chat line for a Bloodbath that ended with no clan kill. Sent on the global thread, not a region. */
    private void announceBloodbathWithoutWinner() {
        MineClans.runSync(() -> {
            ConfigWrapper messages = MineClans.getInstance().getMessages();
            Bukkit.broadcastMessage(messages.getText("event.bloodbath.no-winner.broadcast"));
        });
    }

    private void resetBloodbath() {
        bloodbathTally.reset();
        bloodbathClans.clear();
        bloodbathLastKill.clear();
        bloodbathFeed = new BloodbathRules.KillFeedThrottle(KILL_FEED_GAP_MILLIS);
    }

    /**
     * Judges one player kill for a Bloodbath event and counts it when valid. Returns null when this event is not a
     * running Bloodbath. Safe off the main thread: all state is concurrent and no Bukkit API is used.
     *
     * @param victimRevealed whether the victim was within the reveal radius of the killer when the kill happened
     */
    public BloodbathRules.Verdict onBloodbathKill(FactionPlayer killer, FactionPlayer victim, boolean victimRevealed,
            long now) {
        if (!isBloodbath() || !isActive() || killer == null || victim == null) {
            return null;
        }
        BloodbathSettings settings = config.getBloodbath();
        Faction killerFaction = killer.getFaction();
        Faction victimFaction = victim.getFaction();
        String killerClan = killerFaction == null ? null : killerFaction.getId().toString();
        String victimClan = victimFaction == null ? null : victimFaction.getId().toString();
        boolean allied = killerFaction != null && victimFaction != null
                && killerFaction.getRelationType(victimFaction.getId()) == RelationType.ALLY;
        String pair = killer.getPlayerId() + ">" + victim.getPlayerId();
        Long last = bloodbathLastKill.get(pair);

        BloodbathRules.Verdict verdict = BloodbathRules.judgeKill(killerClan, victimClan, allied,
                settings.isAlliesCount(), victimRevealed, last == null ? BloodbathRules.NEVER : last, now,
                settings.getRepeatCooldownMillis());
        if (verdict == BloodbathRules.Verdict.COUNTED) {
            bloodbathClans.putIfAbsent(killerClan, killerFaction);
            bloodbathTally.recordKill(killerClan, now);
            bloodbathLastKill.put(pair, now);
            // A clan with a valid kill took part in this run, so the clan task counter credits it.
            participants.add(killerFaction.getId());
            announceBloodbathKill(killer, victim, killerFaction, victimFaction, now);
        }
        return verdict;
    }

    /**
     * Kill-feed line for the members of the two clans involved, at most one per {@link #KILL_FEED_GAP_MILLIS}. Runs on
     * the victim's region thread; each recipient gets the line on their own thread.
     */
    private void announceBloodbathKill(FactionPlayer killer, FactionPlayer victim, Faction killerFaction,
            Faction victimFaction, long now) {
        if (!bloodbathFeed.tryAcquire(now)) {
            return;
        }
        final java.util.Set<UUID> involved = new java.util.HashSet<>(killerFaction.getMembers());
        involved.addAll(victimFaction.getMembers());
        final String killerName = killer.getName();
        final String victimName = victim.getName();
        final String killerClan = killerFaction.getName();
        final String victimClan = victimFaction.getName();
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!involved.contains(player.getUniqueId())) {
                continue;
            }
            MineClans.runForEntity(player, () -> {
                if (!player.isOnline()) {
                    return;
                }
                ConfigWrapper messages = MineClans.getInstance().getMessages(player);
                player.sendMessage(messages.getText("event.bloodbath.kill-feed", "%killer%", killerName,
                        "%killerClan%", killerClan, "%victim%", victimName, "%victimClan%", victimClan));
            });
        }
    }

    /** Global chat summary of the three clans with the most Bloodbath kills. Sent on the global thread. */
    private void announceBloodbathSummary() {
        List<String> top = BloodbathRules.topClans(bloodbathTally.kills(), bloodbathTally.reachedAt(), 3);
        if (top.isEmpty()) {
            return;
        }
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < top.size(); i++) {
            Faction clan = bloodbathClans.get(top.get(i));
            String clanName = clan == null ? top.get(i) : clan.getName();
            lines.add(messagesLine(i + 1, clanName, bloodbathTally.killsOf(top.get(i))));
        }
        MineClans.runSync(() -> {
            ConfigWrapper messages = MineClans.getInstance().getMessages();
            Bukkit.broadcastMessage(messages.getText("event.bloodbath.summary.header"));
            for (String line : lines) {
                Bukkit.broadcastMessage(line);
            }
        });
    }

    private static String messagesLine(int rank, String clanName, long kills) {
        return MineClans.getInstance().getMessages().getText("event.bloodbath.summary.line", "%rank%",
                String.valueOf(rank), "%clan%", clanName, "%kills%", String.valueOf(kills));
    }

    /** Bloodbath winner by most kills, or null when no clan has a kill (the event then has no winner). */
    public Faction resolveBloodbathWinner() {
        if (!isBloodbath()) {
            return null;
        }
        String clan = bloodbathTally.winner();
        return clan == null ? null : bloodbathClans.get(clan);
    }

    /**
     * Points each participating clan scored in this run: its objective points plus its counted Bloodbath kills. The
     * clan task counter uses this for {@code events.min-score}, so a clan that only took part without scoring gets no
     * credit.
     */
    public Map<UUID, Integer> scoresByClan() {
        Map<UUID, Integer> scores = new java.util.HashMap<>();
        for (UUID clan : participants) {
            long total = 0;
            for (EventObjective objective : objectives.values()) {
                total += objective.getScoreOf(clan);
            }
            if (isBloodbath()) {
                total += bloodbathTally.killsOf(clan.toString());
            }
            scores.put(clan, (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, total)));
        }
        return scores;
    }

    /** Kills counted so far for a clan in this Bloodbath, for the scoreboard and tests. */
    public long getBloodbathKills(Faction faction) {
        return faction == null ? 0 : bloodbathTally.killsOf(faction.getId().toString());
    }

    /**
     * Atomically ends an active event. Exactly one caller gets true; a second finish that races it gets false, so
     * the winner reward is paid once.
     */
    boolean claimEnd() {
        return isActive.compareAndSet(true, false);
    }

    public boolean isActive() {
        return this.isActive.get();
    }

    public EventConfig getConfig() {
        return config;
    }

    public String getName() {
        return config.getName();
    }

    public void setActive(boolean active) {
        this.isActive.set(active);
    }

    public Collection<EventObjective> getObjectives() {
        return objectives.values();
    }
}
