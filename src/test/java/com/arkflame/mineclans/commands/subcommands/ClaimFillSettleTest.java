package com.arkflame.mineclans.commands.subcommands;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import org.junit.Test;

import com.arkflame.mineclans.api.results.ClaimResult;
import com.arkflame.mineclans.claims.ClaimFillRules;

/**
 * The success side of a {@code /f claim fill}: only a written batch fires the achievement trigger, and the report
 * carries the cell count. The claim write is a recorder, so no server or database runs.
 */
public class ClaimFillSettleTest {
    private final UUID factionId = UUID.randomUUID();
    private final List<ClaimFillRules.Cell> cells = Arrays.asList(new ClaimFillRules.Cell(1, 2),
            new ClaimFillRules.Cell(1, 3), new ClaimFillRules.Cell(2, 3));
    private final Predicate<ClaimFillRules.Cell> overlaps = cell -> false;
    private final List<UUID> triggers = new ArrayList<>();

    private FactionsClaimCommand.FillReport settle(ClaimResult result, List<Object> writerSeen) {
        return FactionsClaimCommand.settleFill(cells, overlaps, (batch, guard) -> {
            writerSeen.add(batch);
            writerSeen.add(guard);
            return result;
        }, triggers::add, factionId, blocked -> "blocked:" + blocked.getMessagePath());
    }

    @Test
    public void aWrittenBatchFiresTheAchievementTriggerOnceForTheClan() {
        List<Object> seen = new ArrayList<>();

        FactionsClaimCommand.FillReport report = settle(ClaimResult.SUCCESS, seen);

        assertEquals(Collections.singletonList(factionId), triggers);
        assertEquals(com.arkflame.mineclans.claims.ClaimFillRules.Outcome.OK, report.outcome);
        assertEquals(3, report.count);
    }

    @Test
    public void theWriterReceivesTheSameBatchAndOverlapRule() {
        List<Object> seen = new ArrayList<>();

        settle(ClaimResult.SUCCESS, seen);

        assertSame(cells, seen.get(0));
        assertSame(overlaps, seen.get(1));
    }

    @Test
    public void aFailedWriteDoesNotFireTheTrigger() {
        FactionsClaimCommand.FillReport report = settle(ClaimResult.WRITE_FAILED, new ArrayList<>());

        assertTrue("no trigger on a failed write", triggers.isEmpty());
        assertEquals(ClaimFillRules.Outcome.WRITE_FAILED, report.outcome);
        assertEquals(0, report.count);
    }

    @Test
    public void aBlockedBatchDoesNotFireTheTriggerAndCarriesTheReason() {
        FactionsClaimCommand.FillReport report = settle(ClaimResult.CLAIM_LIMIT_REACHED, new ArrayList<>());

        assertTrue("no trigger when the batch is refused", triggers.isEmpty());
        assertEquals(ClaimFillRules.Outcome.BLOCKED, report.outcome);
        assertEquals("blocked:factions.claim.limit_reached", report.reason);
    }
}
