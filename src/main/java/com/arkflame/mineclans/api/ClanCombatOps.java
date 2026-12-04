package com.arkflame.mineclans.api;

import java.util.HashSet;
import java.util.Map;
import java.util.OptionalInt;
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
import com.arkflame.mineclans.features.AchievementRewardService;
import com.arkflame.mineclans.features.KillMilestoneFeature;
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

        return recordKill(factionPlayer, factionPlayer.getFaction(), killed.getUniqueId(), killedPlayer.getFaction(), new PluginKillPorts(ctx));
    }

    /** Side effects of a kill that need the database or the plugin. Fakes replace them in tests. */
    interface KillPorts {
        void persistPlayer(FactionPlayer player);

        void persistFaction(Faction faction);

        /** Counts the kill on the war scoreboard; the production port never blocks the caller. */
        void recordWarKill(UUID killerFaction, UUID victimFaction);
    }

    /**
     * Applies one kill by {@code killer} of the player {@code killedId}, whose clan is {@code killedFaction}
     * (null when none). Each store is persisted at most once per kill, player before clan.
     */
    static AddKillResult recordKill(FactionPlayer killer, Faction faction, UUID killedId, Faction killedFaction,
            KillPorts ports) {

        if (faction == null) {
            return new AddKillResult(AddKillResultType.NO_FACTION);
        }

        // Ignore kills within the same faction
        if (killedFaction != null && faction.getId().equals(killedFaction.getId())) {
            return new AddKillResult(AddKillResultType.SAME_FACTION);
        }

        // Add kill to the faction player and possibly to the faction
        boolean playerKill = killer.addKill(killedId);
        // The starting count comes from the same lock as the increment, so concurrent kills announce each milestone once.
        OptionalInt clanKillsBefore = faction.addKillReportingBefore(killedId);
        boolean factionKill = clanKillsBefore.isPresent();
        if (playerKill || factionKill) {
            if (playerKill) {
                ports.persistPlayer(killer);
            }
            if (factionKill) {
                ports.persistFaction(faction);
                AchievementRewardService.clanChanged(faction.getId());
                int before = clanKillsBefore.getAsInt();
                KillMilestoneFeature.announce(MineClans.getInstance(), faction, before, before + 1);
            }
            if (ClanCombatRules.isWarKill(killedFaction != null && isEnemy(faction, killedFaction), factionKill)) {
                ports.recordWarKill(faction.getId(), killedFaction.getId());
            }
            return new AddKillResult(AddKillResultType.SUCCESS);
        }
        return new AddKillResult(AddKillResultType.ALREADY_KILLED);
    }

    /** Production kill ports: the real database executor and war service. */
    private static final class PluginKillPorts implements KillPorts {
        private final ApiContext ctx;

        PluginKillPorts(ApiContext ctx) {
            this.ctx = ctx;
        }

        @Override
        public void persistPlayer(FactionPlayer player) {
            ctx.factionPlayerManager.save(player);
        }

        @Override
        public void persistFaction(Faction faction) {
            ctx.factionManager.saveFactionToDatabase(faction);
        }

        @Override
        public void recordWarKill(UUID killerFaction, UUID victimFaction) {
            ClanCombatOps.recordWarKill(killerFaction, victimFaction);
        }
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
        return recordDeath(factionPlayer, new PluginDeathPorts(ctx));
    }

    /** Side effects of a death that need the database, the redis bus or the clan total. Fakes replace them in tests. */
    interface DeathPorts {
        /** Configured power lost per death; non-positive means none. */
        double configuredPowerLoss();

        /** The clan of the player, or null when the player has none. */
        Faction clanOf(FactionPlayer player);

        /** Recomputes the clan total after the member's power changed. */
        void refreshClanPower(Faction clan);

        /** Writes the profile to the database. */
        void persist(FactionPlayer player);

        /** Sends the power change to the other servers. */
        void publishPowerChange(UUID playerId, double delta);
    }

    /**
     * Applies one death. A null profile (player not loaded) changes nothing and persists nothing. Order: deaths,
     * power loss, clan total, one persist, then the redis publish of the power that was actually applied.
     */
    static AddDeathResult recordDeath(FactionPlayer factionPlayer, DeathPorts ports) {
        if (factionPlayer == null) {
            return new AddDeathResult(AddDeathResult.AddDeathResultState.NO_PLAYER, null);
        }
        try {
            factionPlayer.setDeaths(factionPlayer.getDeaths() + 1);
            double powerLoss = com.arkflame.mineclans.claims.ClaimRules.sanitizedDeathLoss(
                    ports.configuredPowerLoss(), com.arkflame.mineclans.models.Faction.powerEnabled());
            double applied = 0D;
            if (powerLoss > 0) {
                double before = factionPlayer.getPower();
                factionPlayer.addPower(-powerLoss);
                // The floor may cut the loss short; other servers must apply the same amount that was lost here
                applied = factionPlayer.getPower() - before;
                Faction clan = ports.clanOf(factionPlayer);
                if (ClanCombatRules.powerLossRefreshesFaction(powerLoss, clan != null)) {
                    // Without this the clan total keeps the pre-death power until some other update runs
                    ports.refreshClanPower(clan);
                }
            }
            ports.persist(factionPlayer);
            if (applied != 0D && factionPlayer.getPlayerId() != null) {
                ports.publishPowerChange(factionPlayer.getPlayerId(), applied);
            }
            return new AddDeathResult(AddDeathResult.AddDeathResultState.SUCCESS, factionPlayer);
        } catch (Exception e) {
            return new AddDeathResult(AddDeathResult.AddDeathResultState.ERROR, factionPlayer);
        }
    }

    /** Production ports: the real config, clan, database and redis bus. */
    private static final class PluginDeathPorts implements DeathPorts {
        private final ApiContext ctx;

        PluginDeathPorts(ApiContext ctx) {
            this.ctx = ctx;
        }

        @Override
        public double configuredPowerLoss() {
            com.arkflame.mineclans.services.ConfigService configs = MineClans.getInstance().getConfigService();
            return configs == null ? 0D : configs.getDouble("power", "power-loss-on-death", 0D);
        }

        @Override
        public Faction clanOf(FactionPlayer player) {
            return player.getFaction();
        }

        @Override
        public void refreshClanPower(Faction clan) {
            clan.updatePower();
        }

        @Override
        public void persist(FactionPlayer player) {
            ctx.factionPlayerManager.save(player);
        }

        @Override
        public void publishPowerChange(UUID playerId, double delta) {
            ctx.redisProvider.updatePower(playerId, delta);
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
