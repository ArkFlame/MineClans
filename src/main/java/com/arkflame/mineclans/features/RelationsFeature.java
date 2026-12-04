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
                    List<String[]> rows = new ArrayList<>();
                    for (Relation relation : own.getRelations().values()) {
                        Faction other = plugin.getFactionManager().getFaction(relation.getTargetFactionId());
                        String name = other != null ? other.getName() : relation.getTargetFactionId().toString();
                        rows.add(new String[] {relation.getRelationType().name().toLowerCase(Locale.ROOT), name});
                    }
                    for (RelationRequest request : service().pendingRequests(own)) {
                        Faction other = plugin.getFactionManager().getFaction(request.getRequesterId());
                        rows.add(new String[] {"request_" + request.getRelationType().name().toLowerCase(Locale.ROOT),
                                other != null ? other.getName() : request.getRequesterId().toString()});
                    }
                    return rows;
                }, rows -> showList(player, rows));
            }
            return;
        }
        if (args.length == 2) {
            handle(player, args[0], args[1]);
            return;
        }
        send(player, "relations.usage");
    }

    private void showList(Player player, List<String[]> rows) {
        java.util.Map<String, List<String>> groups = new java.util.LinkedHashMap<>();
        for (String key : new String[] {"ally", "truce", "enemy", "neutral", "request_ally", "request_truce",
                "request_enemy", "request_neutral"}) {
            groups.put(key, new ArrayList<>());
        }
        for (String[] row : rows) {
            List<String> group = groups.get(row[0]);
            if (group != null) {
                group.add(row[1]);
            }
        }
        send(player, "relations.header");
        boolean any = false;
        for (java.util.Map.Entry<String, List<String>> entry : groups.entrySet()) {
            List<String> names = entry.getValue();
            if (names.isEmpty()) {
                continue;
            }
            any = true;
            Collections.sort(names, String.CASE_INSENSITIVE_ORDER);
            send(player, "relations.group." + entry.getKey(), "%count%", String.valueOf(names.size()));
            for (String name : names) {
                send(player, "relations.entry", "%faction%", name);
            }
        }
        if (!any) {
            send(player, "relations.none");
        }
        send(player, "relations.footer");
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
        if (!RelationTransitions.isKnown(action)) {
            send(player, "relations.usage");
            return;
        }
        Faction own = faction(player, true);
        if (own == null) {
            return;
        }
        query(player, () -> resolveRelation(player, own, action, otherName), result -> announce(player, own, result));
    }

    /** Works out the relation change for one command, applies it, and returns the result key for {@link #announce}. */
    private String resolveRelation(Player player, Faction own, String action, String otherName) {
        Faction other = plugin.getFactionManager().getFaction(otherName);
        boolean otherMissing = other == null;
        boolean same = !otherMissing && other.getId().equals(own.getId());
        RelationType pending = null;
        RelationType current = null;
        if (!otherMissing && !same) {
            RelationRequest request = service().findRequest(own, other);
            pending = request == null ? null : request.getRelationType();
            Relation relation = own.getRelation(other.getId());
            current = relation == null ? null : relation.getRelationType();
        }
        RelationTransitions.Outcome outcome = RelationTransitions.decide(action, otherMissing, same, pending,
                current, service().canAddAlly(own), service().canAddEnemy(own));
        if (outcome.clearRequest) {
            service().clearRequest(other, own);
        }
        return applyOutcome(player, own, other, outcome);
    }

    /** Applies a decided outcome to both factions and returns its result key. */
    private String applyOutcome(Player player, Faction own, Faction other, RelationTransitions.Outcome outcome) {
        switch (outcome.kind) {
            case MISSING:
                return "missing";
            case SAME:
                return "same";
            case NO_REQUEST:
                return "no-request";
            case DENIED:
                return "denied";
            case LIMIT_ALLY:
                return "limit-ally";
            case ACCEPTED:
                service().applyMutual(own, other, outcome.type);
                plugin.getFactionManager().saveFactionToDatabase(own);
                plugin.getFactionManager().saveFactionToDatabase(other);
                return "accepted:" + outcome.type.name();
            case ALREADY:
                return "already";
            case LIMIT_ENEMY:
                return "limit-enemy";
            case SET_ENEMY:
                service().apply(own, other, RelationType.ENEMY);
                plugin.getFactionManager().saveFactionToDatabase(own);
                // Same hook as ClanRelationOps (webhook, war timer, WarDeclaredEvent), so /f relation and the API agree.
                if (plugin.getWarService() != null) {
                    plugin.getWarService().declared(player, own, other);
                }
                return "set:" + other.getName();
            case SET_NEUTRAL:
                service().apply(own, other, RelationType.NEUTRAL);
                plugin.getFactionManager().saveFactionToDatabase(own);
                return "set:" + other.getName();
            default:
                service().createRequest(own, other, outcome.type);
                return "requested:" + other.getName() + ":" + outcome.type.name();
        }
    }

    /** Message key (under the catalog root) for a result key from {@link #resolveRelation}. */
    static String messageKey(String result) {
        if (result.startsWith("accepted:")) {
            return "relations.accepted";
        }
        if (result.startsWith("requested:")) {
            return "relations.requested";
        }
        if (result.startsWith("set:")) {
            return "relations.set";
        }
        return "relations." + result;
    }

    /** Placeholder pairs for {@link #messageKey}. Relation names are lower case in the messages. */
    static String[] placeholders(String result) {
        if (result.startsWith("accepted:")) {
            return new String[] {"%relation%", result.substring("accepted:".length()).toLowerCase(Locale.ROOT)};
        }
        if (result.startsWith("requested:")) {
            String[] parts = result.split(":");
            return new String[] {"%faction%", parts[1], "%relation%", parts[2].toLowerCase(Locale.ROOT)};
        }
        if (result.startsWith("set:")) {
            return new String[] {"%faction%", result.substring("set:".length())};
        }
        return new String[0];
    }

    /** Sends the player the message for a result key from {@link #resolveRelation}. */
    private void announce(Player player, Faction own, String result) {
        if (result.startsWith("requested:")) {
            String[] parts = result.split(":");
            notifyRequest(parts[1], own, parts[2]);
        }
        send(player, messageKey(result), placeholders(result));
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
