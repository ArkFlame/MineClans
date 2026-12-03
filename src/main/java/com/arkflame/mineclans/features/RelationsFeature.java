package com.arkflame.mineclans.features;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.bukkit.entity.Player;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.Relation;
import com.arkflame.mineclans.models.RelationRequest;
import com.arkflame.mineclans.services.RelationsService;

public final class RelationsFeature extends FeatureCommand {
    public RelationsFeature(MineClans plugin) {
        super(plugin, "relations", "relations");
    }

    private RelationsService service() {
        return plugin.getRelationsService();
    }

    @Override
    public void execute(Player player, String[] args) {
        if (!player.hasPermission("mineclans.relations")) {
            send(player, "no-permission");
            return;
        }
        if (args.length == 0 || "list".equalsIgnoreCase(args[0])) {
            Faction own = faction(player, false);
            if (own != null) {
                query(player, () -> {
                    List<String> rows = new ArrayList<>(service().relationNames(own));
                    Collection<RelationRequest> requests = service().pendingRequests(own);
                    List<String> incoming = new ArrayList<>();
                    for (RelationRequest request : requests) {
                        Faction other = plugin.getFactionManager().getFactionIfCached(request.getRequesterId());
                        incoming.add((other != null ? other.getName() : request.getRequesterId().toString())
                                + ":" + request.getRelationType().name().toLowerCase(Locale.ROOT));
                    }
                    return new String[] {String.join(", ", rows), String.join(", ", incoming)};
                }, values -> {
                    send(player, values[0].isEmpty() ? "relations.none" : "relations.list", "%relations%", values[0]);
                    if (!values[1].isEmpty()) {
                        send(player, "relations.requests", "%requests%", values[1]);
                    }
                });
            }
            return;
        }
        if (args.length == 2) {
            handle(player, args[0], args[1]);
            return;
        }
        send(player, "relations.usage");
    }

    public static void handle(Player player, String action, String otherName) {
        MineClans plugin = MineClans.getInstance();
        RelationsFeature feature = new RelationsFeature(plugin);
        if (!feature.enabled()) {
            feature.disabled(player);
            return;
        }
        if (!player.hasPermission("mineclans.relations")) {
            feature.send(player, "no-permission");
            return;
        }
        feature.act(player, action.toLowerCase(Locale.ROOT), otherName);
    }

    private void act(Player player, String action, String otherName) {
        RelationType requestType;
        switch (action) {
            case "ally":
                requestType = RelationType.ALLY;
                break;
            case "truce":
                requestType = RelationType.TRUCE;
                break;
            case "enemy":
                requestType = RelationType.ENEMY;
                break;
            case "neutral":
                requestType = RelationType.NEUTRAL;
                break;
            case "accept":
            case "deny":
                requestType = null;
                break;
            default:
                send(player, "relations.usage");
                return;
        }
        Faction own = faction(player, true);
        if (own == null) {
            return;
        }
        query(player, () -> {
            Faction other = plugin.getFactionManager().getFaction(otherName);
            if (other == null) {
                return "missing";
            }
            if (other.getId().equals(own.getId())) {
                return "same";
            }
            if ("accept".equals(action) || "deny".equals(action)) {
                RelationRequest request = service().findRequest(own, other);
                if (request == null) {
                    return "no-request";
                }
                service().clearRequest(other, own);
                if ("deny".equals(action)) {
                    return "denied";
                }
                RelationType type = request.getRelationType();
                if (type == RelationType.ALLY && !service().canAddAlly(own)) {
                    return "limit-ally";
                }
                service().applyMutual(own, other, type);
                plugin.getFactionManager().saveFactionToDatabase(own);
                plugin.getFactionManager().saveFactionToDatabase(other);
                return "accepted:" + type.name();
            }
            RelationRequest pending = service().findRequest(own, other);
            if (pending != null && pending.getRelationType() == requestType) {
                service().clearRequest(other, own);
                if (requestType == RelationType.ALLY && !service().canAddAlly(own)) {
                    return "limit-ally";
                }
                service().applyMutual(own, other, requestType);
                plugin.getFactionManager().saveFactionToDatabase(own);
                plugin.getFactionManager().saveFactionToDatabase(other);
                return "accepted:" + requestType.name();
            }
            Relation current = own.getRelation(other.getId());
            if (current != null && current.getRelationType() == requestType) {
                return "already";
            }
            if (requestType == RelationType.ENEMY) {
                if (!service().canAddEnemy(own)) {
                    return "limit-enemy";
                }
                service().apply(own, other, RelationType.ENEMY);
                plugin.getFactionManager().saveFactionToDatabase(own);
                // Same hook as ClanRelationOps (webhook, war timer, WarDeclaredEvent), so /f relation and the API agree.
                if (plugin.getWarService() != null) {
                    plugin.getWarService().declared(player, own, other);
                }
                return "set:" + other.getName();
            }
            if (requestType == RelationType.NEUTRAL) {
                service().apply(own, other, RelationType.NEUTRAL);
                plugin.getFactionManager().saveFactionToDatabase(own);
                return "set:" + other.getName();
            }
            if (requestType == RelationType.ALLY && !service().canAddAlly(own)) {
                return "limit-ally";
            }
            service().createRequest(own, other, requestType);
            return "requested:" + other.getName() + ":" + requestType.name();
        }, result -> {
            if (result.startsWith("accepted:")) {
                send(player, "relations.accepted", "%relation%",
                        result.substring("accepted:".length()).toLowerCase(Locale.ROOT));
            } else if (result.startsWith("requested:")) {
                String[] parts = result.split(":");
                send(player, "relations.requested", "%faction%", parts[1],
                        "%relation%", parts[2].toLowerCase(Locale.ROOT));
                notifyRequest(parts[1], own, parts[2]);
            } else if (result.startsWith("set:")) {
                send(player, "relations.set", "%faction%", result.substring(4));
            } else {
                send(player, "relations." + result);
            }
        });
    }

    private void notifyRequest(String targetName, Faction requester, String type) {
        Faction target = plugin.getFactionManager().getFactionIfCached(targetName);
        if (target == null || requester == null) {
            return;
        }
        target.sendLocalizedMessage("features.relations.incoming",
                "%faction%", requester.getName(), "%relation%", type.toLowerCase(Locale.ROOT));
    }

    @Override
    public List<String> complete(Player player, String[] args) {
        if (args.length == 1) {
            return Arrays.asList("list", "ally", "truce", "enemy", "neutral", "accept", "deny");
        }
        if (args.length == 2) {
            List<String> names = new ArrayList<>(plugin.getFactionManager().getCachedNames());
            Collections.sort(names);
            return names;
        }
        return Collections.emptyList();
    }
}
