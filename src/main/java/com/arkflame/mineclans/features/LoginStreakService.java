package com.arkflame.mineclans.features;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.features.LoginStreakRules.Step;
import com.arkflame.mineclans.providers.daos.sql.PlayerLoginStreakDAO;
import com.arkflame.mineclans.scheduler.EconomyThread;

import net.milkbowl.vault.economy.Economy;

/**
 * Daily login streak. On join, a new local day either extends the player's streak, starts it again after a gap, or
 * changes nothing. The read and the write run on the database lane; money, commands and messages hop to the
 * economy thread and the player's own thread. Off unless {@code login-streak.yml} sets {@code enabled: true}.
 * Nothing runs on a timer: the streak is only checked when the player joins.
 */
public final class LoginStreakService {
    static final String FEATURE = "login-streak";

    private final MineClans plugin;

    public LoginStreakService(MineClans plugin) {
        this.plugin = plugin;
    }

    public boolean enabled() {
        return plugin.getConfigService().getBoolean(FEATURE, "enabled", false);
    }

    /** Checks the join's day on the database lane and rewards it when it is a new day. Completes at once when off. */
    public CompletableFuture<Void> onJoin(Player player) {
        if (!enabled()) {
            return CompletableFuture.completedFuture(null);
        }
        UUID id = player.getUniqueId();
        ZoneId zone = LoginStreakRules.zone(text(FEATURE, "timezone"));
        int cap = plugin.getConfigService().getInt(FEATURE, "cap", LoginStreakRules.DEFAULT_CAP);
        long now = System.currentTimeMillis();
        return plugin.getDatabaseExecutor().supply(() -> claim(id, now, zone, cap)).thenAccept(step -> {
            if (step != null) {
                reward(player, step);
            }
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "MineClans could not check the login streak", error);
            return null;
        });
    }

    /** Database lane: reads the stored streak, applies the rule and writes only when the day counts. */
    Step claim(UUID id, long now, ZoneId zone, int cap) {
        return claimOn(plugin.getDatabaseProvider().getPlayerLoginStreakDAO(), id, now, zone, cap);
    }

    /** The read-then-write of {@link #claim} against a given DAO. Returns the step when the day counts, else null. */
    static Step claimOn(PlayerLoginStreakDAO dao, UUID id, long now, ZoneId zone, int cap) {
        // The database executor has two lanes, so two joins of one player can run at once. The lock makes the
        // read, the rule and the write one step per player within this server; the lock is striped by player.
        synchronized (claimLock(id)) {
            PlayerLoginStreakDAO.Row row = dao.find(id);
            long today = LoginStreakRules.dayOf(now, zone);
            Step step = LoginStreakRules.step(row == null ? null : row.lastDay, row == null ? 0 : row.streak, today,
                    cap);
            if (step.rewarded) {
                dao.save(id, step.lastDay, step.streak);
                return step;
            }
            return null;
        }
    }

    private static final int CLAIM_LOCKS = 64;
    private static final Object[] CLAIM_LOCK_STRIPES = newLocks(CLAIM_LOCKS);

    private static Object[] newLocks(int count) {
        Object[] locks = new Object[count];
        for (int i = 0; i < count; i++) {
            locks[i] = new Object();
        }
        return locks;
    }

    private static Object claimLock(UUID id) {
        return CLAIM_LOCK_STRIPES[Math.floorMod(id.hashCode(), CLAIM_LOCKS)];
    }

    private void reward(Player player, Step step) {
        double money = AchievementRewards.moneyOf(FEATURE + ".reward.money-per-day",
                LoginStreakRules.money(number("money-per-day"), step.streak));
        List<String> commands = commands();
        boolean pay = money > 0.0 && plugin.isVaultHooked();
        MineClans.runForEntity(player, () -> {
            // The online check runs here, on the player's own thread; the economy thread never touches the player.
            if (!player.isOnline()) {
                return;
            }
            if (pay) {
                depositOnEconomyThread(player, money);
            }
            for (String command : commands) {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(),
                        LoginStreakRules.command(command, player.getName(), step.streak));
            }
            String key = step.reset ? "reset" : "day";
            player.sendMessage(plugin.getLanguages().messages(player.getUniqueId())
                    .getText("features." + FEATURE + "." + key, "%streak%", Integer.toString(step.streak)));
        });
    }

    /**
     * Vault is not thread-safe, so the deposit hops to the economy thread. The caller has already checked that the
     * player is online on the player's thread; the economy lambda does not call Bukkit player state.
     */
    private void depositOnEconomyThread(Player player, double money) {
        EconomyThread.server().call(() -> {
            Economy economy = plugin.getVaultEconomy();
            if (economy != null) {
                economy.depositPlayer(player, money);
            }
            return null;
        }).exceptionally(error -> {
            plugin.getLogger().log(Level.WARNING, "MineClans could not pay a login streak reward", error);
            return null;
        });
    }

    private List<String> commands() {
        List<String> out = new ArrayList<>();
        Object raw = plugin.getConfigService().get(FEATURE, "reward.commands");
        if (raw instanceof List) {
            for (Object item : (List<?>) raw) {
                if (item != null) {
                    out.add(item.toString());
                }
            }
        }
        return out;
    }

    private double number(String path) {
        return plugin.getConfigService().getDouble(FEATURE, "reward." + path, 0.0);
    }

    private String text(String feature, String path) {
        Object raw = plugin.getConfigService().get(feature, path);
        return raw == null ? null : raw.toString();
    }
}
