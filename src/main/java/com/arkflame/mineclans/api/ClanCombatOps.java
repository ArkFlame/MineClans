package com.arkflame.mineclans.api;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.results.AddDeathResult;
import com.arkflame.mineclans.api.results.AddEventsWonResult;
import com.arkflame.mineclans.api.results.AddEventsWonResult.AddEventsWonResultType;
import com.arkflame.mineclans.api.results.AddKillResult;
import com.arkflame.mineclans.api.results.AddKillResult.AddKillResultType;
import com.arkflame.mineclans.api.results.FocusResult;
import com.arkflame.mineclans.api.results.FocusResult.FocusResultType;
import com.arkflame.mineclans.api.results.RallyResult;
import com.arkflame.mineclans.api.results.RallyResult.RallyResultType;
import com.arkflame.mineclans.enums.RelationType;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.events.ClanEvent;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.models.Relation;

/** Package-private delegate behind {@link MineClansAPI}; call through the facade. */
final class ClanCombatOps {
    private final ApiContext ctx;

    ClanCombatOps(ApiContext ctx) {
        this.ctx = ctx;
    }

    FocusResult focus(Player player, String factionName) {
        FactionPlayer factionPlayer = ctx.factionPlayerManager.getOrLoad(player.getUniqueId());
        if (factionPlayer == null) {
            return new FocusResult(FocusResultType.NOT_IN_FACTION);
        }
        Faction faction = factionPlayer.getFaction();
        if (faction == null) {
            return new FocusResult(FocusResultType.NOT_IN_FACTION);
        }

        if (factionPlayer.getRank().isLowerThan(Rank.RECRUIT)) {
            return new FocusResult(FocusResultType.NO_PERMISSION);
        }

        Faction targetFaction = MineClans.getInstance().getFactionManager().getFaction(factionName);
        if (targetFaction == null) {
            faction.setFocusedFaction(null);
            return new FocusResult(FocusResultType.FACTION_NOT_FOUND);
        }

        if (faction == targetFaction) {
            return new FocusResult(FocusResultType.SAME_FACTION);
        }

        faction.setFocusedFaction(targetFaction.getId());
        ctx.redisProvider.focus(faction.getId(), targetFaction.getId());

        return new FocusResult(FocusResultType.SUCCESS);
    }

    void updatePower(FactionPlayer player, double amount, boolean publishUpdate) {
        if (applyPower(player, amount, publishUpdate)) {
            Faction faction = player.getFaction();
            if (faction != null) {
                faction.updatePower();
            }
        }
    }

    void regeneratePower(Map<FactionPlayer, Double> updates) {
        Set<Faction> changedFactions = new HashSet<>();
        for (Map.Entry<FactionPlayer, Double> entry : updates.entrySet()) {
            FactionPlayer player = entry.getKey();
            double amount = entry.getValue();
            if (player.addPower(amount)) {
                try {
                    savePower(player, amount);
                    Faction faction = player.getFaction();
                    if (faction != null) {
                        changedFactions.add(faction);
                    }
                } catch (RuntimeException error) {
                    MineClans.getInstance().getLogger().log(Level.WARNING, "Could not save regenerated power", error);
                }
            }
        }
        for (Faction faction : changedFactions) {
            faction.updatePower();
        }
    }

    private boolean applyPower(FactionPlayer player, double amount, boolean publishUpdate) {
        if (player == null || !player.addPower(amount)) {
            return false;
        }
        if (publishUpdate) {
            savePower(player, amount);
        }
        return true;
    }

    private void savePower(FactionPlayer player, double amount) {
        ctx.factionPlayerManager.save(player);
        ctx.redisProvider.updatePower(player.getPlayerId(), amount);
    }

    void updatePower(Player player, double amount, boolean publishUpdate) {
        FactionPlayer factionPlayer = ctx.getFactionPlayer(player);
        updatePower(factionPlayer, amount, publishUpdate);
    }

    AddKillResult addKill(Player player, Player killed) {
        FactionPlayer factionPlayer = ctx.getFactionPlayer(player);
        FactionPlayer killedPlayer = ctx.getFactionPlayer(killed);

        // Ensure both players exist in the system
        if (factionPlayer == null || killedPlayer == null) {
            return new AddKillResult(AddKillResultType.PLAYER_NOT_FOUND);
        }

        Faction faction = factionPlayer.getFaction();

        if (faction == null) {
            return new AddKillResult(AddKillResultType.NO_FACTION);
        }

        Faction killedFaction = killedPlayer.getFaction();

        // Ignore kills within the same faction
        if (ctx.isSameFaction(faction, killedFaction)) {
            return new AddKillResult(AddKillResultType.SAME_FACTION);
        }

        // Add kill to the faction player and possibly to the faction
        boolean playerKill = factionPlayer.addKill(killed.getUniqueId());
        boolean factionKill = faction.addKill(killed.getUniqueId());
        if (playerKill || factionKill) {
            if (playerKill) {
                ctx.factionPlayerManager.save(factionPlayer);
            }
            if (factionKill) {
                ctx.factionManager.saveFactionToDatabase(faction);
            }
            if (ClanCombatRules.isWarKill(killedFaction != null && isEnemy(faction, killedFaction), factionKill)) {
                recordWarKill(faction.getId(), killedFaction.getId());
            }
            return new AddKillResult(AddKillResultType.SUCCESS);
        }
        return new AddKillResult(AddKillResultType.ALREADY_KILLED);
    }

    /** True when {@code from} has declared {@code to} an enemy, which makes kills between them war kills. */
    private static boolean isEnemy(Faction from, Faction to) {
        Relation relation = from.getRelation(to.getId());
        return relation != null && relation.getRelationType() == RelationType.ENEMY;
    }

    /** Counts the kill for the war scoreboard on the database executor; never blocks the server tick. */
    private static void recordWarKill(UUID killerFaction, UUID victimFaction) {
        MineClans plugin = MineClans.getInstance();
        if (plugin == null || plugin.getConfigService() == null || !plugin.getConfigService().isEnabled("war")) {
            return;
        }
        plugin.getDatabaseExecutor().run(() -> {
            plugin.getDatabaseProvider().getWarKillDAO().addKill(killerFaction, victimFaction);
            // Same database thread: a war that reaches its kill limit settles right here.
            if (plugin.getWarService() != null) {
                plugin.getWarService().afterKill(killerFaction, victimFaction);
            }
        }).whenComplete((ignored, error) -> {
                    if (error != null) {
                        plugin.getLogger().log(Level.WARNING, "Could not record war kill", error);
                    }
                });
    }

    int getKills(Player player) {
        FactionPlayer factionPlayer = ctx.getFactionPlayer(player);

        if (factionPlayer == null) {
            return 0;
        }

        return factionPlayer.getKills();
    }

    AddEventsWonResult addEvenstsWon(Player player) {
        FactionPlayer factionPlayer = ctx.getFactionPlayer(player);

        // Ensure player exist in the system
        if (factionPlayer == null) {
            return new AddEventsWonResult(AddEventsWonResultType.PLAYER_NOT_FOUND);
        }

        Faction faction = factionPlayer.getFaction();

        if (faction == null) {
            return new AddEventsWonResult(AddEventsWonResultType.NO_FACTION);
        }

        // Add event won
        faction.addEventsWon();
        return new AddEventsWonResult(AddEventsWonResultType.SUCCESS);
    }

    int getEventsWon(Player player) {
        FactionPlayer factionPlayer = ctx.getFactionPlayer(player);

        if (factionPlayer == null) {
            return 0;
        }

        Faction faction = factionPlayer.getFaction();

        if (faction == null) {
            return 0;
        }

        return faction.getEventsWon();
    }

    ClanEvent getCurrentEvent() {
        return MineClans.getInstance().getClanEventScheduler().getEvent();
    }

    AddDeathResult addDeath(Player player) {
        FactionPlayer factionPlayer = ctx.factionPlayerManager.getOrLoad(player.getUniqueId());

        if (factionPlayer == null) {
            return new AddDeathResult(AddDeathResult.AddDeathResultState.NO_PLAYER, factionPlayer);
        }

        try {
            factionPlayer.setDeaths(factionPlayer.getDeaths() + 1);
            com.arkflame.mineclans.services.ConfigService configs = MineClans.getInstance().getConfigService();
            double powerLoss = com.arkflame.mineclans.claims.ClaimRules.sanitizedDeathLoss(
                    configs == null ? 0D : configs.getDouble("power", "power-loss-on-death", 0D));
            if (powerLoss > 0) {
                factionPlayer.addPower(-powerLoss);
                Faction faction = factionPlayer.getFaction();
                if (ClanCombatRules.powerLossRefreshesFaction(powerLoss, faction != null)) {
                    // Without this the clan total keeps the pre-death power until some other update runs
                    faction.updatePower();
                }
            }
            ctx.factionPlayerManager.save(factionPlayer);
            return new AddDeathResult(AddDeathResult.AddDeathResultState.SUCCESS, factionPlayer);
        } catch (Exception e) {
            return new AddDeathResult(AddDeathResult.AddDeathResultState.ERROR, factionPlayer);
        }
    }

    RallyResult rally(Player player) {
        Faction faction = ctx.getFaction(player);
        if (faction == null) {
            return new RallyResult(RallyResultType.NO_FACTION);
        }
        UUID playerId = player.getUniqueId();
        if (faction.getRank(playerId).isLowerThan(Rank.RECRUIT)) {
            return new RallyResult(RallyResultType.NO_RANK);
        }
        if (faction.hasRallyCooldown()) {
            return new RallyResult(RallyResultType.IN_COOLDOWN);
        }
        faction.setRally(player.getLocation());
        faction.sendLocalizedMessage("factions.rally.success",
                "%player%", player.getName(),
                "%x%", player.getLocation().getBlockX(),
                "%z%", player.getLocation().getBlockZ());
        return new RallyResult(RallyResultType.SUCCESS);
    }

}
