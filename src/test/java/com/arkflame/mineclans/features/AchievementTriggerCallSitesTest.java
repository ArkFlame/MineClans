package com.arkflame.mineclans.features;

import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.Test;

/**
 * Keeps the achievement evaluation triggers wired into the paths that change a clan's numbers: a kick (from the command
 * and from the async API) and the completion of a {@code /f claim fill}. Those paths need a live server to run, so this
 * checks that each method body calls {@link AchievementRewardService#clanChanged}. Runs from the project root.
 */
public class AchievementTriggerCallSitesTest {
    private static final String CALL = "AchievementRewardService.clanChanged(";
    private static final Path MEMBER_OPS = Paths.get("src/main/java/com/arkflame/mineclans/api/ClanMemberOps.java");
    private static final Path LIFECYCLE = Paths.get(
            "src/main/java/com/arkflame/mineclans/services/FactionLifecycleService.java");
    private static final Path CLAIM_COMMAND = Paths.get(
            "src/main/java/com/arkflame/mineclans/commands/subcommands/FactionsClaimCommand.java");

    @Test
    public void kickFromTheCommandTriggersAnEvaluation() throws IOException {
        assertTrue("applyKickSideEffects must call " + CALL,
                methodBody(MEMBER_OPS, "private void applyKickSideEffects(").contains(CALL));
    }

    @Test
    public void kickFromTheAsyncApiTriggersAnEvaluation() throws IOException {
        assertTrue("kickPlayer must call " + CALL,
                methodBody(LIFECYCLE, "public CompletableFuture<Void> kickPlayer(").contains(CALL));
    }

    @Test
    public void completedClaimFillTriggersAnEvaluation() throws IOException {
        assertTrue("a successful fill must call " + CALL,
                methodBody(CLAIM_COMMAND, "private static FillReport claimPlannedFill(").contains(CALL));
    }

    /** The text from the method's signature to the closing brace at the method's indent (four spaces). */
    private static String methodBody(Path file, String signature) throws IOException {
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        int start = text.indexOf(signature);
        if (start < 0) {
            return "";
        }
        int end = text.indexOf("\n    }\n", start);
        return end < 0 ? text.substring(start) : text.substring(start, end);
    }
}
