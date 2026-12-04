package com.arkflame.mineclans.features;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.features.JoinRequestRules.Decision;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;

/**
 * Join requests to a closed clan: /f request &lt;clan&gt; asks to join, /f requests lists the pending asks,
 * /f accept &lt;player&gt; approves one (it becomes an invite, so the player then runs /f join) and /f deny &lt;player&gt;
 * drops it. Requests are stored as feature rows of the clan (feature "requests", key = player UUID, value = name), so
 * no schema change is needed. Every database call runs on the database executor.
 */
public final class JoinRequestFeature extends FeatureCommand {
    static final String REQUESTS = "requests";
    private static final String PERMISSION = "mineclans.requests";
    private static final int DEFAULT_MAX_PENDING = 20;

    public JoinRequestFeature(MineClans plugin) {
        super(plugin, "requests", REQUESTS);
    }

    /** Dispatch from /f request, /f requests, /f accept and /f deny. The feature switch and permission run first. */
    public static void handle(Player player, String action, String[] args) {
        JoinRequestFeature feature = new JoinRequestFeature(MineClans.getInstance());
        if (feature.refuseIfDisabled(player)) {
            return;
        }
        if (!player.hasPermission(PERMISSION)) {
            feature.send(player, "no-permission");
            return;
        }
        switch (action.toLowerCase(Locale.ROOT)) {
            case "request":
                feature.request(player, args);
                break;
            case "requests":
                feature.list(player);
                break;
            case "accept":
                feature.review(player, args, true);
                break;
            case "deny":
                feature.review(player, args, false);
                break;
            default:
                feature.send(player, "requests.usage");
                break;
        }
    }

    @Override
    public void execute(Player player, String[] args) {
        handle(player, name, args);
    }

    /** Tab completion is not offered: names come from the database and a tab press must not query it. */
    @Override
    public List<String> complete(Player player, String[] args) {
        return Collections.emptyList();
    }

    private void request(Player player, String[] args) {
        if (args.length != 1) {
            send(player, "requests.request-usage");
            return;
        }
        FactionPlayer self = member(player);
        boolean inClan = self != null && self.getFaction() != null;
        Faction clan = plugin.getFactionManager().getFaction(args[0]);
        if (clan == null) {
            send(player, "requests.clan-missing", "%clan%", args[0]);
            return;
        }
        UUID playerId = player.getUniqueId();
        UUID clanId = clan.getId();
        boolean open = clan.isOpen();
        int cap = JoinRequestRules.clampCap(maxPending());
        guardedWrite(player, clanId, () -> {
            // Ban and pending reads hit the database, so they run here on the database executor.
            boolean banned = ExtrasFeature.isBanned(clan, playerId);
            Map<String, String> pending = dao().getFeatures(clanId, REQUESTS);
            Decision decision = JoinRequestRules.decideRequest(inClan, open, banned,
                    pending.containsKey(playerId.toString()), pending.size(), cap);
            if (decision == Decision.ALLOWED) {
                dao().setFeature(clanId, REQUESTS, playerId.toString(), player.getName());
            }
            return decision;
        }, decision -> replyRequest(player, clan.getName(), decision));
    }

    private void replyRequest(Player player, String clanName, Decision decision) {
        switch (decision) {
            case ALLOWED:
                send(player, "requests.requested", "%clan%", clanName);
                break;
            case ALREADY_IN_CLAN:
                send(player, "requests.already-in-clan");
                break;
            case CLAN_OPEN:
                send(player, "requests.clan-open", "%clan%", clanName);
                break;
            case BANNED:
                send(player, "requests.banned", "%clan%", clanName);
                break;
            case ALREADY_PENDING:
                send(player, "requests.already-pending", "%clan%", clanName);
                break;
            default:
                send(player, "requests.full", "%clan%", clanName);
                break;
        }
    }

    private void list(Player player) {
        Faction own = faction(player, true);
        if (own == null) {
            return;
        }
        query(player, () -> dao().getFeatures(own.getId(), REQUESTS), pending -> {
            if (pending.isEmpty()) {
                send(player, "requests.none");
                return;
            }
            send(player, "requests.header", "%count%", Integer.toString(pending.size()));
            for (String name : pending.values()) {
                send(player, "requests.line", "%player%", name);
            }
        });
    }

    private void review(Player player, String[] args, boolean approve) {
        Faction own = faction(player, true);
        if (own == null) {
            return;
        }
        if (args.length != 1) {
            send(player, approve ? "requests.accept-usage" : "requests.deny-usage");
            return;
        }
        UUID clanId = own.getId();
        guardedWrite(player, clanId, () -> {
            String key = pendingKey(dao().getFeatures(clanId, REQUESTS), args[0]);
            if (key == null) {
                return null;
            }
            dao().setFeature(clanId, REQUESTS, key, null);
            if (approve) {
                plugin.getDatabaseProvider().getInvitedDAO().addInvitedMember(clanId, UUID.fromString(key));
            }
            return args[0];
        }, name -> {
            if (name == null) {
                send(player, "requests.not-found", "%player%", args[0]);
            } else {
                send(player, approve ? "requests.accepted" : "requests.denied", "%player%", name);
            }
        });
    }

    /** The stored player key whose name matches, ignoring case, or null when no request has that name. */
    static String pendingKey(Map<String, String> pending, String name) {
        for (Map.Entry<String, String> entry : pending.entrySet()) {
            if (entry.getValue() != null && entry.getValue().equalsIgnoreCase(name)) {
                return entry.getKey();
            }
        }
        return null;
    }

    private int maxPending() {
        Object configured = plugin.getConfigService().get(REQUESTS, "max-pending");
        return configured instanceof Number ? ((Number) configured).intValue() : DEFAULT_MAX_PENDING;
    }
}
