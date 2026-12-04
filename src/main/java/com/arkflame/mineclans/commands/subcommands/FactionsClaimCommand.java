package com.arkflame.mineclans.commands.subcommands;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

import org.bukkit.Chunk;
import org.bukkit.entity.Player;
import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.api.MineClansAPI;
import com.arkflame.mineclans.claims.ClaimFillRules;
import com.arkflame.mineclans.features.AchievementRewardService;
import com.arkflame.mineclans.claims.ClaimedChunks;
import com.arkflame.mineclans.claims.OverlapMemo;
import com.arkflame.mineclans.hooks.WorldGuardReflectionUtil;
import com.arkflame.mineclans.api.results.ClaimResult;
import com.arkflame.mineclans.enums.Rank;
import com.arkflame.mineclans.models.ChunkCoordinate;
import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.models.FactionPlayer;
import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.modernlib.utils.ChatColors;
import com.arkflame.mineclans.utils.LocationUtil;
import com.arkflame.mineclans.utils.NumberUtil;

public class FactionsClaimCommand {
    private static final String BASE_PATH = "factions.claim.";

    public static void onCommand(Player player, ModernArguments args) {
        MineClans mineClans = MineClans.getInstance();
        MineClansAPI api = mineClans.getAPI();
        ConfigWrapper messages = mineClans.getMessages(player);

        if (!mineClans.getCfg().getBoolean("claims.enabled", true)) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "disabled")));
            return;
        }

        // Check if player is in a faction
        Faction faction = api.getFaction(player);
        if (faction == null) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "not_in_faction")));
            return;
        }

        // Check player permissions
        FactionPlayer factionPlayer = api.getFactionPlayer(player);
        if (factionPlayer == null || !factionPlayer.getRank().isEqualOrHigherThan(Rank.COLEADER)
                || !com.arkflame.mineclans.services.RoleGate.allowed(player, "claim")) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "no_permission")));
            return;
        }

        if (!LocationUtil.isChunkLoaded(player.getLocation())) {
            return;
        }

        int chunkX = player.getLocation().getBlockX() >> 4;
        int chunkZ = player.getLocation().getBlockZ() >> 4;
        String worldName = player.getLocation().getWorld().getName();

        if (args != null && "fill".equalsIgnoreCase(args.getText(0))) {
            fill(player, faction, chunkX, chunkZ, worldName);
            return;
        }

        // WorldGuard is asked here, on the player's region, and the answer is kept in a memo. The database lane reads
        // only that memo (fail closed), so the claim never asks WorldGuard off the region.
        final WorldGuardReflectionUtil worldGuard = MineClans.getInstance().getWorldGuardIntegration();
        final OverlapMemo overlaps = new OverlapMemo(cell -> worldGuard != null && worldGuard.isEnabled()
                && worldGuard.chunkOverlapsRegion(cell.x, cell.z, worldName));
        if (overlaps.overlaps(new ClaimFillRules.Cell(chunkX, chunkZ))) {
            ChatColors.sendMessage(player, ChatColors.color(messages.getText(BASE_PATH + "overlaps_region")));
            return;
        }

        // Attempt to claim the chunk
        UUID factionId = faction.getId();
        final Predicate<ClaimFillRules.Cell> resolved = overlaps.failClosed();
        MineClans.runDatabaseThenForEntity(player,
                () -> api.claimChunk(player, factionId, chunkX, chunkZ, worldName, true, resolved),
                result -> handleClaimResult(player, result, chunkX, chunkZ, worldName));
    }

    /**
     * {@code /f claim fill}: claims the unclaimed region enclosed around the player, up to {@code fill-max-chunks}.
     * The plan is made and every chunk validated before anything is claimed (all-or-nothing). If a claim is refused
     * midway (another plugin cancels the event, for example), the chunks already taken are released again.
     */
    private static void fill(Player player, Faction faction, int chunkX, int chunkZ, String worldName) {
        MineClans mineClans = MineClans.getInstance();
        MineClansAPI api = mineClans.getAPI();
        ConfigWrapper messages = mineClans.getMessages(player);
        int max = mineClans.getConfigService().getInt("claims", "fill-max-chunks", 25);
        UUID factionId = faction.getId();
        // Plan on the player's thread (in-memory claims, WorldGuard answers resolved here), then write on the lane.
        MineClans.runForEntity(player, () -> {
            PlannedFill planned = planFill(factionId, chunkX, chunkZ, worldName, Math.max(1, max));
            MineClans.runDatabaseThenForEntity(player,
                    () -> claimPlannedFill(player, api, factionId, planned, worldName), report -> {
                        String text;
                        switch (report.outcome) {
                            case OK:
                                text = messages.getText("factions.claim.fill-done", "%count%",
                                        String.valueOf(report.count));
                                mineClans.getSounds().playClaim(player);
                                if (mineClans.getBorders() != null) {
                                    mineClans.getBorders().highlight(player);
                                }
                                break;
                            case START_NOT_FREE:
                                text = messages.getText("factions.claim.fill-start-claimed");
                                break;
                            case UNBOUNDED:
                                text = messages.getText("factions.claim.fill-unbounded", "%max%", String.valueOf(max));
                                break;
                            case LIMIT_REACHED:
                                text = messages.getText("factions.claim.fill-limit", "%count%",
                                        String.valueOf(report.count), "%limit%", String.valueOf(report.limit));
                                break;
                            case WRITE_FAILED:
                                text = messages.getText("factions.claim.write_failed");
                                break;
                            case BLOCKED:
                            default:
                                text = messages.getText("factions.claim.fill-blocked", "%reason%", report.reason);
                                break;
                        }
                        ChatColors.sendMessage(player, ChatColors.color(text));
                    });
        });
    }

    /** Result of one fill attempt, handed back to the player's thread. */
    static final class FillReport {
        final ClaimFillRules.Outcome outcome;
        final int count;
        final int limit;
        final String reason;

        FillReport(ClaimFillRules.Outcome outcome, int count, int limit, String reason) {
            this.outcome = outcome;
            this.count = count;
            this.limit = limit;
            this.reason = reason;
        }
    }

    /**
     * Region-thread half of the fill. The plan reads in-memory claims only. Every WorldGuard overlap answer the plan
     * needs is resolved here, on the player's thread, through an {@link OverlapMemo}, so the database lane never asks
     * WorldGuard. A cell that was not resolved counts as overlapping.
     */
    private static PlannedFill planFill(UUID factionId, int startX, int startZ, String worldName, int max) {
        MineClans mineClans = MineClans.getInstance();
        Faction faction = mineClans.getFactionManager().getFactionIfCached(factionId);
        if (faction == null) {
            return new PlannedFill(new FillReport(ClaimFillRules.Outcome.BLOCKED, 0, 0, "clan not loaded"), null, null);
        }
        final ClaimedChunks claims = mineClans.getAPI().getClaimedChunks();
        final WorldGuardReflectionUtil worldGuard = mineClans.getWorldGuardIntegration();
        final OverlapMemo overlaps = new OverlapMemo(cell -> worldGuard != null && worldGuard.isEnabled()
                && worldGuard.chunkOverlapsRegion(cell.x, cell.z, worldName));
        ClaimFillRules.Plan plan = ClaimFillRules.plan(startX, startZ, max, faction.getClaimedLandCount(),
                faction.getClaimLimit(), (x, z) -> claims.getChunkAt(x, z, worldName) == null
                        && !overlaps.overlaps(new ClaimFillRules.Cell(x, z)));
        if (plan.outcome != ClaimFillRules.Outcome.OK) {
            return new PlannedFill(new FillReport(plan.outcome, plan.regionSize, faction.getClaimLimit(), ""), null, null);
        }
        return new PlannedFill(null, plan, overlaps.failClosed());
    }

    /** Result of {@link #planFill}: either an early report, or a plan with its WorldGuard answers. */
    private static final class PlannedFill {
        final FillReport early;
        final ClaimFillRules.Plan plan;
        final Predicate<ClaimFillRules.Cell> worldGuardOverlaps;

        PlannedFill(FillReport early, ClaimFillRules.Plan plan, Predicate<ClaimFillRules.Cell> worldGuardOverlaps) {
            this.early = early;
            this.plan = plan;
            this.worldGuardOverlaps = worldGuardOverlaps;
        }
    }

    /** Database-lane half of the fill: validate every chunk, then claim, rolling back on a refusal. */
    private static FillReport claimPlannedFill(Player player, MineClansAPI api, UUID factionId, PlannedFill planned,
            String worldName) {
        MineClans mineClans = MineClans.getInstance();
        if (planned.early != null) {
            return planned.early;
        }
        return settleFill(planned.plan.cells, planned.worldGuardOverlaps,
                (cells, overlaps) -> api.claimChunks(player, factionId, cells, worldName, overlaps),
                AchievementRewardService::clanChanged, factionId,
                result -> mineClans.getMessages(player).getText(result.getMessagePath()));
    }

    /** Writes one batch of a fill: the batch is validated and written by {@code writer} in one transaction. */
    interface FillWriter {
        ClaimResult write(List<ClaimFillRules.Cell> cells, Predicate<ClaimFillRules.Cell> worldGuardOverlaps);
    }

    /**
     * Turns the result of one batch write into the report. Only a written batch runs the achievement trigger, so a
     * refused or failed batch never re-evaluates the clan. Package-private so the success path is testable without a
     * server or a database.
     */
    static FillReport settleFill(List<ClaimFillRules.Cell> cells, Predicate<ClaimFillRules.Cell> worldGuardOverlaps,
            FillWriter writer, Consumer<UUID> clanChanged, UUID factionId,
            Function<ClaimResult, String> blockedText) {
        // One batch: validated in memory, checked and written in one transaction, cached once after the commit.
        ClaimResult result = writer.write(cells, worldGuardOverlaps);
        if (result.isSuccess()) {
            clanChanged.accept(factionId);
            return new FillReport(ClaimFillRules.Outcome.OK, cells.size(), 0, "");
        }
        if (result == ClaimResult.WRITE_FAILED) {
            return new FillReport(ClaimFillRules.Outcome.WRITE_FAILED, 0, 0, "");
        }
        return new FillReport(ClaimFillRules.Outcome.BLOCKED, 0, 0, blockedText.apply(result));
    }

    public static void handleClaimResult(Player player, ClaimResult result, int chunkX, int chunkZ, String worldName) {
        MineClans mineClans = MineClans.getInstance();
        ConfigWrapper messages = mineClans.getMessages(player);
        MineClansAPI api = mineClans.getAPI();
        String message = messages.getText(result.getMessagePath());
        ChunkCoordinate existingClaim = api.getClaimedChunks().getChunkAt(chunkX, chunkZ, worldName);
        Faction existingFaction = existingClaim != null
                ? mineClans.getFactionManager().getFactionIfCached(existingClaim.getFactionId())
                : null;
        String ownerName = existingFaction != null ? existingFaction.getDisplayName() : messages.getText("factions.unknown_clan");

        message = message
                .replace("%faction%", ownerName)
                .replace("%x%", String.valueOf(chunkX))
                .replace("%z%", String.valueOf(chunkZ));

        switch (result) {
            case CANCELLED:
                message = messages.getText("factions.claim.cancelled");
                ChatColors.sendMessage(player, ChatColors.color(message));
                break;
            case CLAIM_LIMIT_REACHED:
                FactionPlayer playerData = mineClans.getFactionPlayerManager().getIfCached(player.getUniqueId());
                Faction faction = playerData != null ? playerData.getFaction() : null;
                if (faction == null) {
                    ChatColors.sendMessage(player, ChatColors.color(message));
                    break;
                }
                ChatColors.sendMessage(player, ChatColors.color(message
                        .replace("%needed%", NumberUtil.formatPower(faction.getClaimedLandCount() + 1))
                        .replace("%faction_power%", NumberUtil.formatPower(faction.getPower()))
                        .replace("%hard_limit%", NumberUtil.formatPower(faction.getClaimLimit()))
                        ));
                break;
            default:
                ChatColors.sendMessage(player, ChatColors.color(message));
                break;
        }
        if (result.isSuccess()) {
            mineClans.getSounds().playClaim(player);
            if (mineClans.getBorders() != null) {
                mineClans.getBorders().highlight(player);
            }
        } else {
            mineClans.getSounds().playUpgradeFail(player);
        }
    }
}