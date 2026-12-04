package com.arkflame.mineclans.features;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import com.arkflame.mineclans.features.AchievementRewards.Tier;

/** The progress view gets each track's thresholds in tier order, whatever rewards the tiers carry. */
public class AchievementThresholdsTest {

    @Test
    public void eachTrackKeepsItsTierThresholdsInOrder() {
        List<Tier> kills = AchievementRewards.parseTrack("kills", Arrays.asList(100, 10, 50));
        Map<String, List<Tier>> tracks = Collections.singletonMap("kills", kills);

        Map<String, List<Integer>> out = AchievementsFeature.thresholds(tracks);

        assertEquals(Arrays.asList(10, 50, 100), out.get("kills"));
    }

    @Test
    public void emptyTrackStaysEmptyAndNoTracksGiveNoEntries() {
        Map<String, List<Tier>> tracks = Collections.singletonMap("level", Collections.<Tier>emptyList());

        assertEquals(Collections.emptyList(), AchievementsFeature.thresholds(tracks).get("level"));
        assertEquals(0, AchievementsFeature.thresholds(Collections.<String, List<Tier>>emptyMap()).size());
    }
}
