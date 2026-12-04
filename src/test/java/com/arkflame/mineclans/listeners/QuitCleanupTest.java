package com.arkflame.mineclans.listeners;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import org.bukkit.entity.Player;
import org.junit.Test;

public class QuitCleanupTest {

    private static final UUID ID = new UUID(1L, 2L);

    /** Records every host call in order. Player is passed as null: the fake never dereferences it. */
    private static final class RecordingHost implements QuitCleanupHost {
        final List<String> calls = new ArrayList<>();
        final boolean cachedFaction;
        final boolean rallyPoint;
        final Throwable saveError;

        RecordingHost(boolean cachedFaction, boolean rallyPoint, Throwable saveError) {
            this.cachedFaction = cachedFaction;
            this.rallyPoint = rallyPoint;
            this.saveError = saveError;
        }

        @Override public void stopBorders(Player player) { calls.add("borders"); }
        @Override public void stopGlow(Player player) { calls.add("glow"); }
        @Override public void cancelTeleport(Player player) { calls.add("teleport"); }
        @Override public void hideHolograms(Player player) { calls.add("holograms"); }
        @Override public void forgetLanguage(Player player) { calls.add("language"); }
        @Override public void forgetChatSpy(UUID playerId) {
            calls.add("chatspy:" + playerId.equals(ID));
        }
        @Override public void cancelBankPrompt(UUID playerId) {
            calls.add("bankprompt:" + playerId.equals(ID));
        }
        @Override public boolean hasCachedFaction(UUID playerId) {
            return cachedFaction;
        }
        @Override public boolean hasRallyPoint(UUID playerId) {
            return rallyPoint;
        }
        @Override public void removeFakeBeacon(Player player) { calls.add("beacon"); }
        @Override public void removeFactionEffects(Player player) { calls.add("effects"); }
        @Override public CompletableFuture<?> saveOnQuit(UUID playerId) {
            calls.add("save");
            CompletableFuture<Void> future = new CompletableFuture<>();
            if (saveError != null) {
                future.completeExceptionally(saveError);
            } else {
                future.complete(null);
            }
            return future;
        }
        @Override public void reportSaveFailure(UUID playerId, Throwable error) {
            calls.add("report:" + error.getMessage());
        }
    }

    private static final String BASE_ORDER_NO_FACTION = "borders,glow,teleport,holograms,language,chatspy:true,bankprompt:true,save";

    private static String join(List<String> calls) {
        StringBuilder sb = new StringBuilder();
        for (String c : calls) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(c);
        }
        return sb.toString();
    }

    @Test
    public void everyQuitStepRunsExactlyOnceInTableOrder() {
        // columns: cached faction, rally point, save error, expected call order
        Object[][] table = {
            {false, false, null, BASE_ORDER_NO_FACTION},
            {true, false, null, "borders,glow,teleport,holograms,language,chatspy:true,bankprompt:true,effects,save"},
            {true, true, null, "borders,glow,teleport,holograms,language,chatspy:true,bankprompt:true,beacon,effects,save"},
            {false, true, null, BASE_ORDER_NO_FACTION},
            {false, false, new IllegalStateException("db down"),
                BASE_ORDER_NO_FACTION + ",report:db down"},
            {true, true, new IllegalStateException("db down"),
                "borders,glow,teleport,holograms,language,chatspy:true,bankprompt:true,beacon,effects,save,report:db down"},
        };

        for (Object[] row : table) {
            RecordingHost host = new RecordingHost((Boolean) row[0], (Boolean) row[1], (Throwable) row[2]);
            new QuitCleanup(host).run(ID, null);
            String expected = (String) row[3];
            assertEquals("scenario faction=" + row[0] + " rally=" + row[1] + " error=" + row[2],
                    expected, join(host.calls));
            assertExactlyOnce(host.calls);
        }
    }

    @Test
    public void beaconIsRemovedOnlyWhenFactionHasRallyPoint() {
        Map<String, Integer> counts = new HashMap<>();
        for (boolean rally : new boolean[] {true, false}) {
            RecordingHost host = new RecordingHost(true, rally, null);
            new QuitCleanup(host).run(ID, null);
            counts.put("rally=" + rally, Collections.frequency(host.calls, "beacon"));
        }
        assertEquals(Integer.valueOf(1), counts.get("rally=true"));
        assertEquals(Integer.valueOf(0), counts.get("rally=false"));
    }

    @Test
    public void effectsAreNotRemovedWithoutCachedFaction() {
        RecordingHost host = new RecordingHost(false, true, null);
        new QuitCleanup(host).run(ID, null);
        assertEquals(0, Collections.frequency(host.calls, "effects"));
        assertEquals(0, Collections.frequency(host.calls, "beacon"));
    }

    private static void assertExactlyOnce(List<String> calls) {
        List<String> once = Arrays.asList("borders", "glow", "teleport", "holograms", "language", "save");
        for (String step : once) {
            assertEquals("step " + step + " must run exactly once in " + calls,
                    1, Collections.frequency(calls, step));
        }
        assertEquals(1, calls.stream().filter(c -> c.startsWith("chatspy:")).count());
        assertEquals("the pending bank amount prompt is dropped exactly once",
                1, calls.stream().filter(c -> c.startsWith("bankprompt:")).count());
    }
}
