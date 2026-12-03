package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class PermissionNodesTest {
    @Test
    public void wholeMultipliersMatchTheDeclaredNodes() {
        // config power-multipliers come back from getDoubleList as 2.0, 3.0 ...
        assertEquals("mineclans.power-multiplier.2", PermissionNodes.powerMultiplier(2.0));
        assertEquals("mineclans.power-multiplier.6", PermissionNodes.powerMultiplier(6.0));
    }

    @Test
    public void fractionalMultipliersKeepTheirFraction() {
        assertEquals("mineclans.power-multiplier.1.5", PermissionNodes.powerMultiplier(1.5));
    }

    @Test
    public void powerTiersAreIntegers() {
        assertEquals("mineclans.power.40", PermissionNodes.power(40));
    }

    @Test
    public void nonFiniteValuesDoNotBecomeWholeNumbers() {
        assertEquals("mineclans.power-multiplier.Infinity", PermissionNodes.powerMultiplier(Double.POSITIVE_INFINITY));
    }
}
