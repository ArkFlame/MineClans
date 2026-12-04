package com.arkflame.mineclans.features;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.events.EventDispatcher;
import com.arkflame.mineclans.api.events.HomeChangeEvent;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.utils.ColorUtil;

/**
 * Extra clan commands that did not previously exist: /f delhome, /f ban,
 * /f unban and /f motd. Bans and MOTDs are persisted in the faction feature
 * table so they survive restarts and stay consistent with the other features.
 */
public final class ExtrasFeature extends FeatureCommand implements Listener {
    private static final String BANS = "bans";
    private static final String MOTD = "motd";
    private static final int BANS_PER_PAGE = 10;
    /** Banned names per clan, filled by /f bans and by bans and unbans on this server. Tab completion reads only this. */
    private static final Map<UUID, Set<String>> BAN_NAMES = new ConcurrentHashMap<>();
    /** When each player was last shown the clan MOTD on join, in epoch millis. Throttles rejoin spam. */
    private static final Map<UUID, Long> MOTD_SHOWN = new ConcurrentHashMap<>();

    public ExtrasFeature(MineClans plugin) {
        super(plugin, "extras", "extras");
    }

    public static ExtrasFeature get() {
        return new ExtrasFeature(MineClans.getInstance());
    }

    @Override
    public void execute(Player player, String[] args) {
        if (!player.hasPermission("mineclans.extras")) {
            send(player, "no-permission");
            return;
        }
        if (args.length == 0) {
            send(player, "extras.usage");
            return;
        }
        run(player, args[0].toLowerCase(Locale.ROOT), Arrays.copyOfRange(args, 1, args.length));
    }

    public static void handle(Player player, String action, String[] args) {
        ExtrasFeature feature = get();
        if (!feature.enabled()) {
            feature.disabled(player);
            return;
        }
        if (!player.hasPermission("mineclans.extras")) {
            feature.send(player, "no-permission");
            return;
        }
        feature.run(player, action.toLowerCase(Locale.ROOT), args);
    }

    public static boolean isBanned(Faction faction, UUID playerId) {
        if (faction == null || playerId == null) {
            return false;
        }
        return MineClans.getInstance().getDatabaseProvider().getFactionDAO()
                .getFeatures(faction.getId(), BANS).containsKey(playerId.toString());
    }

    /** Banned names for /f unban completion, from the cache only. Empty until the list was read or changed here. */
    public static List<String> completeUnban(Player player) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || plugin.getFactionPlayerManager() == null) {
            return Collections.emptyList();
        }
        FactionPlayer member = plugin.getFactionPlayerManager().getIfCached(player.getUniqueId());
        Faction own = member == null ? null : member.getFaction();
        Set<String> cached = own == null ? null : BAN_NAMES.get(own.getId());
        return cached == null ? Collections.<String>emptyList() : ClanBanRules.completions(cached, "");
    }

    private void run(Player player, String action, String[] args) {
        switch (action) {
            case "delhome":
                delhome(player);
                break;
            case "ban":
                ban(player, args);
                break;
            case "unban":
                unban(player, args);
                break;
            case "bans":
                bans(player, args);
                break;
            case "motd":
                motd(player, args);
                break;
            default:
                send(player, "extras.usage");
                break;
        }
    }

    private void delhome(Player player) {
        FactionPlayer member = member(player);
        Faction own = member == null ? null : member.getFaction();
        if (own == null) {
            send(player, "no-clan");
            return;
        }
        if (member.getRank().isLowerThan(Rank.COLEADER)) {
            send(player, "extras.delhome-no-permission");
            return;
        }
        query(player, () -> {
            own.setHome(null);
            dao().clearHome(own.getId());
            plugin.getRedisProvider().updateHome(own.getId(), null);
            EventDispatcher.fire(new HomeChangeEvent(player, own, HomeChangeEvent.Action.DELETE, null));
            return true;
        }, ignored -> send(player, "extras.delhome-done"));
    }

    private void ban(Player player, String[] args) {
        Faction own = faction(player, true);
        if (own == null) {
            return;
        }
        if (args.length != 1) {
            send(player, "extras.ban-usage");
            return;
        }
        // Name resolution can wait on a profile lookup, so it runs on the database executor first.
        MineClans.runDatabaseThenForEntity(player, () -> Bukkit.getOfflinePlayer(args[0]), target -> {
            if (target == null || target.getUniqueId() == null) {
                send(player, "extras.player-missing", "%player%", args[0]);
                return;
            }
            UUID targetId = target.getUniqueId();
            if (targetId.equals(player.getUniqueId()) || own.getOwner().equals(targetId)) {
                send(player, "extras.ban-self");
                return;
            }
            guardedWrite(player, own.getId(), () -> {
                dao().setFeature(own.getId(), BANS, targetId.toString(), args[0]);
                BAN_NAMES.computeIfAbsent(own.getId(), id -> ConcurrentHashMap.newKeySet()).add(args[0]);
                return true;
            }, ignored -> send(player, "extras.ban-done", "%player%", args[0]));
        });
    }

    private void unban(Player player, String[] args) {
        Faction own = faction(player, true);
        if (own == null) {
            return;
        }
        if (args.length != 1) {
            send(player, "extras.ban-usage");
            return;
        }
        MineClans.runDatabaseThenForEntity(player, () -> Bukkit.getOfflinePlayer(args[0]), target -> {
            UUID targetId = target == null ? null : target.getUniqueId();
            if (targetId == null) {
                send(player, "extras.player-missing", "%player%", args[0]);
                return;
            }
            guardedWrite(player, own.getId(), () -> {
                dao().setFeature(own.getId(), BANS, targetId.toString(), null);
                Set<String> cached = BAN_NAMES.get(own.getId());
                if (cached != null) {
                    cached.removeIf(name -> name.equalsIgnoreCase(args[0]));
                }
                return true;
            }, ignored -> send(player, "extras.unban-done", "%player%", args[0]));
        });
    }

    /** /f bans [page]: the clan's banned names, read from the database on the database executor. Moderators only. */
    private void bans(Player player, String[] args) {
        Faction own = faction(player, true);
        if (own == null) {
            return;
        }
        int requested = 1;
        if (args.length > 1 || (args.length == 1 && !isPageNumber(args[0]))) {
            send(player, "extras.bans-usage");
            return;
        }
        if (args.length == 1) {
            requested = Integer.parseInt(args[0]);
        }
        final int wanted = requested;
        query(player, () -> {
            List<String> names = ClanBanRules.names(dao().getFeatures(own.getId(), BANS));
            BAN_NAMES.put(own.getId(), ConcurrentHashMap.newKeySet());
            BAN_NAMES.get(own.getId()).addAll(names);
            return names;
        }, names -> {
            if (names.isEmpty()) {
                send(player, "extras.bans-empty");
                return;
            }
            int pages = ClanBanRules.pageCount(names.size(), BANS_PER_PAGE);
            int page = ClanBanRules.clampPage(wanted, pages);
            send(player, "extras.bans-header", "%count%", Integer.toString(names.size()),
                    "%page%", Integer.toString(page), "%pages%", Integer.toString(pages));
            for (String name : ClanBanRules.page(names, page, BANS_PER_PAGE)) {
                send(player, "extras.bans-line", "%player%", name);
            }
        });
    }

    private static boolean isPageNumber(String text) {
        try {
            return Integer.parseInt(text) >= 1;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** Whether motd.yml switches the clan MOTD on. The whole /f motd subcommand follows it. */
    static boolean motdEnabled() {
        MineClans plugin = MineClans.getInstance();
        return plugin != null && plugin.getConfigService() != null && plugin.getConfigService().isEnabled(MOTD);
    }

    private static Object motdSetting(String key) {
        MineClans plugin = MineClans.getInstance();
        return plugin == null || plugin.getConfigService() == null ? null
                : plugin.getConfigService().get(MOTD, key);
    }

    private void motd(Player player, String[] args) {
        if (!motdEnabled()) {
            disabled(player);
            return;
        }
        Faction own = faction(player, false);
        if (own == null) {
            return;
        }
        if (args.length == 0) {
            query(player, () -> dao().getFeatures(own.getId(), MOTD).get("text"),
                    value -> send(player, value == null ? "extras.motd-empty" : "extras.motd-show",
                            "%motd%", value == null ? "" : MotdRules.renderForServer(value, maxLength())));
            return;
        }
        FactionPlayer member = member(player);
        if (member == null || member.getFaction() == null
                || member.getRank().isLowerThan(MotdRules.whoMaySet(String.valueOf(motdSetting("who-may-set"))))) {
            send(player, "extras.no-permission");
            return;
        }
        int max = maxLength();
        // The MOTD keeps its colour codes (for players with mineclans.color); length is judged on visible text.
        // Obfuscation and click or hover JSON are removed before anything is stored.
        String joined = MotdRules.sanitize(String.join(" ", args));
        String text = "clear".equalsIgnoreCase(ColorUtil.strip(joined)) ? null
                : ColorUtil.storable(joined, player.hasPermission(ColorUtil.COLOR_PERMISSION));
        if (text != null && (ColorUtil.visibleLength(text) == 0 || ColorUtil.visibleLength(text) > max
                || text.length() > ColorUtil.MAX_RAW_LENGTH)) {
            send(player, "extras.motd-invalid", "%max%", String.valueOf(max));
            return;
        }
        final String value = text;
        guardedWrite(player, own.getId(), () -> {
            dao().setFeature(own.getId(), MOTD, "text", value);
            return true;
        }, ignored -> send(player, value == null ? "extras.motd-cleared" : "extras.motd-saved",
                "%motd%", value == null ? "" : value));
    }

    /** Visible MOTD length limit from motd.yml. */
    static int maxLength() {
        return MotdRules.maxLength(motdSetting("max-length"));
    }

    /** Clears what the MOTD join shows remembers about a clan that was disbanded. Called from the disband path. */
    public static void forgetClan(UUID clanId) {
        if (clanId != null) {
            BAN_NAMES.remove(clanId);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (!enabled() || !motdEnabled() || !Boolean.TRUE.equals(motdSetting("show-on-join"))) {
            return;
        }
        Player player = event.getPlayer();
        UUID playerId = player.getUniqueId();
        plugin.getFactionPlayerManager().preloadAsync(playerId)
                .thenAccept(member -> {
                    Faction own = member == null ? null : member.getFactionIfCached();
                    if (own == null) {
                        return;
                    }
                    UUID factionId = own.getId();
                    plugin.getDatabaseExecutor().supply(() -> dao().getFeatures(factionId, MOTD).get("text"))
                            .thenAccept(value -> {
                                long now = System.currentTimeMillis();
                                long throttle = MotdRules.throttleMillis(motdSetting("throttle-seconds"));
                                if (!MotdRules.showOnJoin(true, true, value) || !player.isOnline()
                                        || MotdRules.throttled(MOTD_SHOWN.get(playerId), now, throttle)) {
                                    return;
                                }
                                MOTD_SHOWN.put(playerId, now);
                                long delay = MotdRules.joinDelayTicks(motdSetting("join-delay-ticks"));
                                MineClans.runForEntityLater(player, () -> {
                                    // The player may have left during the delay; the throttle stays recorded either way.
                                    if (player.isOnline()) {
                                        send(player, "extras.motd-join", "%motd%",
                                                MotdRules.renderForServer(value, maxLength()));
                                    }
                                }, delay);
                            });
                }).exceptionally(error -> null);
    }

    /**
     * On leave, drops a join-throttle record once its window has passed, so the map only holds players who could
     * still be throttled. A record inside the window stays, so a quick rejoin does not repeat the MOTD.
     */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        long throttle = MotdRules.throttleMillis(motdSetting("throttle-seconds"));
        long now = System.currentTimeMillis();
        MOTD_SHOWN.computeIfPresent(event.getPlayer().getUniqueId(),
                (id, shownAt) -> now - shownAt >= throttle ? null : shownAt);
    }
}
