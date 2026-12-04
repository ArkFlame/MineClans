package com.arkflame.mineclans.features;

import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.logging.Level;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.providers.daos.sql.FactionDAO;
import com.arkflame.mineclans.services.ClanWrites;

public abstract class FeatureCommand {
    protected final MineClans plugin;
    protected final FeatureSeam seam;
    public final String name;
    protected final String feature;

    protected FeatureCommand(MineClans plugin, String name, String feature) {
        this(plugin, new PluginFeatureSeam(plugin), name, feature);
    }

    /**
     * Test constructor. The plugin may be null when every path under test stays on the seam; the production constructor
     * above is the only one the server uses.
     */
    protected FeatureCommand(MineClans plugin, FeatureSeam seam, String name, String feature) {
        this.plugin = plugin;
        this.seam = seam;
        this.name = name;
        this.feature = feature;
    }

    public boolean enabled() {
        return seam.enabled(feature);
    }

    /** Feature gates are read from ConfigService so tests can assert them directly. */
    public static boolean enabled(com.arkflame.mineclans.services.ConfigService configs, String feature) {
        return configs != null && configs.isEnabled(feature);
    }

    public abstract void execute(Player player, String[] args);

    public List<String> complete(Player player, String[] args) {
        return Collections.emptyList();
    }

    protected void send(Player player, String key, String... replacements) {
        seam.reply(player, key, replacements);
    }

    public void disabled(Player player) {
        send(player, "disabled");
    }

    protected FactionPlayer member(Player player) {
        return plugin.getFactionPlayerManager().getIfCached(player.getUniqueId());
    }

    /**
     * The sender's clan, or null after replying {@code no-clan} (not in a clan or not cached) or {@code no-permission}
     * (an edit by a player below moderator). Runs before the caller's own feature switch and argument checks.
     */
    protected Faction faction(Player player, boolean edit) {
        FeatureSeam.Standing standing = seam.standing(player.getUniqueId());
        if (standing == null || standing.clan == null) {
            send(player, "no-clan");
            return null;
        }
        if (edit && standing.rank.isLowerThan(Rank.MODERATOR)) {
            send(player, "no-permission");
            return null;
        }
        return standing.clan;
    }

    /**
     * Step 1 of the one check order every feature subcommand follows: the feature switch. A disabled feature replies
     * {@code disabled} to everyone, so the reply never reveals whether the sender is in a clan.
     *
     * @return true when the switch is off; the reply has been sent and the caller must return
     */
    protected boolean refuseIfDisabled(Player player) {
        if (enabled()) {
            return false;
        }
        disabled(player);
        return true;
    }

    /**
     * The one check order for feature subcommands: 1) the feature switch ({@link #refuseIfDisabled}), 2) the sender's
     * clan and rank ({@link #faction}), 3) the subcommand's own argument checks, which run only after a non-null
     * return. A permission check the feature needs goes after step 1 and before step 2, since it reveals no clan state.
     *
     * @return the clan, or null after replying with {@code disabled}, {@code no-clan} or {@code no-permission}
     */
    protected Faction gate(Player player, boolean edit) {
        if (refuseIfDisabled(player)) {
            return null;
        }
        return faction(player, edit);
    }

    protected FactionDAO dao() {
        return plugin.getDatabaseProvider().getFactionDAO();
    }

    /**
     * Runs a clan-keyed write through the disband guard. When the clan is being disbanded the write is not
     * run, the reply is replaced by a "clan gone" message, so the player never sees a success for a skipped write.
     */
    protected <T> void guardedWrite(Player player, UUID clanId, Callable<T> work, Consumer<T> reply) {
        query(player, () -> ClanWrites.run(plugin.getDisbandTombstones(), clanId, work), outcome -> {
            if (outcome.admitted) {
                reply.accept(outcome.value);
            } else {
                send(player, "clan-gone");
            }
        });
    }

    protected <T> void query(Player player, Callable<T> work, Consumer<T> reply) {
        plugin.getDatabaseExecutor().supply(work).whenComplete((result, error) -> {
            if (error != null) {
                plugin.getLogger().log(Level.WARNING, "MineClans " + feature + " operation failed", error);
            }
            MineClans.runForEntity(player, () -> {
                if (error == null) {
                    try {
                        reply.accept(result);
                    } catch (RuntimeException failure) {
                        // A broken reply must never fail silently: log it and tell the player something went wrong.
                        plugin.getLogger().log(Level.WARNING, "MineClans " + feature + " reply failed", failure);
                        send(player, "error");
                    }
                } else {
                    send(player, "error");
                }
            });
        });
    }
}
