package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import com.arkflame.mineclans.features.AchievementRewards.Tier;

public class AchievementRewardsTest {

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> out = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            out.put((String) pairs[i], pairs[i + 1]);
        }
        return out;
    }

    private static List<Tier> kills() {
        return AchievementRewards.parseTrack("kills", Arrays.asList(
                50,
                map("at", 10, "title", "Slayer", "reward", map("money", 250.0,
                        "commands", Arrays.asList("give %player% diamond 1", "say %clan% reached 10"))),
                map("at", 100, "title", "Reaper")));
    }

    @Test
    public void plainNumbersAndMapEntriesAreParsedAndSortedByThreshold() {
        List<Tier> tiers = kills();

        assertEquals(Arrays.asList(10, 50, 100), thresholds(tiers));
        assertEquals("Slayer", tiers.get(0).title);
        assertEquals(250.0, tiers.get(0).money, 0.0);
        assertEquals(2, tiers.get(0).commands.size());
        assertNull(tiers.get(1).title);
        assertEquals(0.0, tiers.get(1).money, 0.0);
        assertTrue(tiers.get(1).commands.isEmpty());
    }

    @Test
    public void badEntriesAreDroppedAndDuplicatesKeepTheFirst() {
        List<Tier> tiers = AchievementRewards.parseTrack("level", Arrays.asList(
                -1, "x", map("title", "no threshold"), map("at", 2, "title", "first"),
                map("at", 2, "title", "second"), "2", 0));

        assertEquals(Arrays.asList(2), thresholds(tiers));
        assertEquals("first", tiers.get(0).title);
    }

    @Test
    public void nullOrMissingTrackGivesNoTiers() {
        assertTrue(AchievementRewards.parseTrack("kills", null).isEmpty());
        assertTrue(AchievementRewards.parseTrack("kills", Collections.emptyList()).isEmpty());
    }

    @Test
    public void onlyTiersAtOrBelowTheValueAreDue() {
        Map<String, List<Tier>> tiers = new HashMap<>();
        tiers.put("kills", kills());

        List<Tier> due = AchievementRewards.due(tiers, Collections.singletonMap("kills", 50L));

        assertEquals(Arrays.asList(10, 50), thresholds(due));
    }

    @Test
    public void keysAreTrackAndThreshold() {
        assertEquals("kills:10", kills().get(0).key());
    }

    @Test
    public void commandPlaceholdersAreReplaced() {
        assertEquals("give Steve diamond 1 Blue_Clan",
                AchievementRewards.command("give %player% diamond 1 %clan%", "Steve", "Blue Clan"));
        assertEquals("no placeholders", AchievementRewards.command("no placeholders", "Steve", "Blue"));
    }

    @Test
    public void clanNameCannotInjectSelectorsSeparatorsOrArguments() {
        // A clan name is user text. Selectors, ';', spaces and newlines must not reach the console as syntax.
        assertEquals("say x__e_type_zombie___op_Bob_",
                AchievementRewards.command("say %clan%", "Bob", "x @e[type=zombie]; op Bob\n"));
        assertEquals("kill Steve", AchievementRewards.command("kill %player%", "Steve", "x"));
        assertEquals("say a_player_b_c", AchievementRewards.command("say %clan%", "Bob", "a%player%b\"c"));
    }

    @Test
    public void onlyCommandsNamingPlayerRunPerMember() {
        assertTrue(AchievementRewards.perPlayer("give %player% diamond 1"));
        assertFalse(AchievementRewards.perPlayer("broadcast %clan% reached 10"));
        assertFalse(AchievementRewards.perPlayer("say hello"));
    }

    @Test
    public void titleIsTheHighestGrantedTierThatHasOne() {
        List<Tier> granted = AchievementRewards.parseTrack("kills", Arrays.asList(
                map("at", 10, "title", "Slayer"), map("at", 50), map("at", 100, "title", "Reaper")));

        assertEquals("Slayer", AchievementRewards.title(granted.subList(0, 2)));
        assertEquals("Reaper", AchievementRewards.title(granted));
        assertNull(AchievementRewards.title(granted.subList(1, 2)));
        assertNull(AchievementRewards.title(Collections.<Tier>emptyList()));
    }

    @Test
    public void grantedKeysSelectTheTiersThatCountForTheTitle() {
        Map<String, List<Tier>> tiers = new HashMap<>();
        tiers.put("kills", kills());

        assertEquals("Slayer", AchievementRewards.titleFor(tiers, Collections.singleton("kills:10")));
        assertEquals("Reaper", AchievementRewards.titleFor(tiers,
                new java.util.HashSet<>(Arrays.asList("kills:10", "kills:100"))));
        assertNull(AchievementRewards.titleFor(tiers, Collections.singleton("kills:50")));
    }

    private static List<Integer> thresholds(List<Tier> tiers) {
        java.util.List<Integer> out = new java.util.ArrayList<>();
        for (Tier tier : tiers) {
            out.add(tier.threshold);
        }
        return out;
    }
}
