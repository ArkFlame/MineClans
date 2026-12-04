package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import org.junit.Test;

/**
 * Payouts pick their recipients on the server thread, where the online check is safe, and hand the economy thread a
 * fixed list. {@link AchievementRewards#onlineOf} is that filter.
 */
public class AchievementOnlineRecipientsTest {

    @Test
    public void keepsOnlyPlayersThatAreOnlineInOrder() {
        Set<String> online = Collections.singleton("bob");
        List<String> members = Arrays.asList("ann", "bob", "cy");
        List<String> recipients = AchievementRewards.onlineOf(members, online::contains);
        assertEquals(Collections.singletonList("bob"), recipients);
    }

    @Test
    public void noMembersOnlineGivesAnEmptyList() {
        List<String> recipients = AchievementRewards.onlineOf(new ArrayList<String>(), name -> true);
        assertEquals(Collections.emptyList(), recipients);
    }

    @Test
    public void theCheckRunsOncePerMemberSoTheListIsFixedBeforeTheHop() {
        final int[] calls = { 0 };
        List<String> members = Arrays.asList("a", "b", "c");
        AchievementRewards.onlineOf(members, name -> {
            calls[0]++;
            return true;
        });
        assertEquals(3, calls[0]);
    }
}
