package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.Test;

public class QuestRewardSplitTest {

    @Test
    public void countBelowStackLimitIsOneStack() {
        assertEquals(Arrays.asList(16), QuestService.splitIntoStacks(16, 64));
    }

    @Test
    public void countAboveStackLimitIsSplitNotClamped() {
        assertEquals(Arrays.asList(64, 36), QuestService.splitIntoStacks(100, 64));
    }

    @Test
    public void exactMultipleProducesFullStacks() {
        assertEquals(Arrays.asList(64, 64, 64), QuestService.splitIntoStacks(192, 64));
    }

    @Test
    public void unstackableItemsGetOneItemPerStack() {
        assertEquals(Arrays.asList(1, 1, 1), QuestService.splitIntoStacks(3, 1));
    }

    @Test
    public void nonPositiveCountsGiveNoStacks() {
        assertTrue(QuestService.splitIntoStacks(0, 64).isEmpty());
        assertTrue(QuestService.splitIntoStacks(-5, 64).isEmpty());
    }

    @Test
    public void totalItemsAreAlwaysPreserved() {
        for (int count = 1; count <= 300; count++) {
            int total = 0;
            for (int size : QuestService.splitIntoStacks(count, 16)) {
                assertTrue(size >= 1 && size <= 16);
                total += size;
            }
            assertEquals(count, total);
        }
    }
}
