package com.arkflame.mineclans.features;

import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.Test;

/**
 * Source-scan residue for the achievement trigger. The command kick and the {@code /f claim fill} success are now
 * behavioural tests ({@code MemberLeaveStepsTest}, {@code ClaimFillSettleTest}). The async API kick in
 * {@code FactionLifecycleService.kickPlayer} is still checked by source, because it runs {@code Bukkit.getPlayer} and
 * {@code MineClans.runSync} statics and so cannot run without a server. It must call
 * {@link AchievementRewardService#clanChanged} after the member leaves. Runs from the project root.
 */
public class AchievementTriggerCallSitesTest {
    private static final String CALL = "AchievementRewardService.clanChanged(";
    private static final Path LIFECYCLE = Paths.get(
            "src/main/java/com/arkflame/mineclans/services/FactionLifecycleService.java");

    @Test
    public void kickFromTheAsyncApiTriggersAnEvaluation() throws IOException {
        assertTrue("kickPlayer must call " + CALL,
                methodBody(LIFECYCLE, "public CompletableFuture<Void> kickPlayer(").contains(CALL));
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
