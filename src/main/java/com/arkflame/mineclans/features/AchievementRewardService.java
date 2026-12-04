package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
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

    private final MineClans plugin;
    private final ClanTitleCache titles = new ClanTitleCache();

    public AchievementRewardService(MineClans plugin) {
        this.plugin = plugin;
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
        if (!titles.beginLoad(clanId)) {
            return;
        }
        plugin.getDatabaseExecutor().run(() -> refreshTitle(clanId)).exceptionally(error -> {
            titles.abortLoad(clanId);
            plugin.getLogger().log(Level.WARNING, "MineClans could not load an achievement title", error);
            return null;
        });
    }

    /**
     * Reads the clan's granted tiers and sets its title. Call on the database lane (the /f info view does this
     * before it builds its text), so the title is right without a prior /f achievements read.
     */
    public void refreshTitle(UUID clanId) {
        ClanAchievementDAO dao = plugin.getDatabaseProvider().getClanAchievementDAO();
        titles.finishLoad(clanId, AchievementRewards.titleFor(configuredTracks(), dao.granted(clanId)));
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
        Map<String, List<Tier>> tracks = configuredTracks();
        ClanAchievementDAO dao = plugin.getDatabaseProvider().getClanAchievementDAO();
        List<Tier> granted = new ArrayList<>();
        if (rewardsEnabled()) {
            LiveClanStats stats = new LiveClanStats(plugin);
            stats.remember(faction);
            Map<String, Long> values = values(stats, clanId);
            long now = System.currentTimeMillis();
            for (Tier tier : AchievementRewards.due(tracks, values)) {
                if (dao.grantIfAbsent(clanId, tier.key(), now)) {
                    granted.add(tier);
                }
            }
        }
        titles.put(clanId, AchievementRewards.titleFor(tracks, dao.granted(clanId)));
        return granted;
    }

    /** Pays money, runs reward commands and tells the online members about each newly granted tier. */
    public void announce(Faction faction, List<Tier> granted) {
        if (granted.isEmpty()) {
            return;
        }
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
        if (tier.money <= 0.0 || !plugin.isVaultHooked()) {
            return;
        }
        // Non-blocking, like the clan event payout: a Vault provider is not thread-safe, so the call hops first.
        EconomyThread.server().call(() -> {
            Economy economy = plugin.getVaultEconomy();
            if (economy != null) {
                for (Player player : online) {
                    if (player.isOnline()) {
                        economy.depositPlayer(player, tier.money);
                    }
                }
            }
            return null;
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "MineClans could not pay an achievement reward", error);
            return null;
        });
    }

    private void runCommands(List<Player> online, Faction faction, Tier tier) {
        if (tier.commands.isEmpty()) {
            return;
        }
        for (Player player : online) {
            MineClans.runForEntity(player, () -> {
                if (!player.isOnline()) {
                    return;
                }
                for (String command : tier.commands) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                            AchievementRewards.command(command, player.getName(), faction.getDisplayName()));
                }
            });
        }
    }

    private String text(String key, String... replacements) {
        return plugin.getMessages().getText("features.achievements." + key, replacements);
    }
}
