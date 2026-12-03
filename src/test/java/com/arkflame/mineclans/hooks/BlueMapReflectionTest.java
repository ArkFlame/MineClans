package com.arkflame.mineclans.hooks;

import static org.junit.Assert.assertEquals;

import java.util.UUID;

import org.junit.Test;

/** The BlueMap bridge calls the API by name only; these tests pin the overload choice it relies on. */
public class BlueMapReflectionTest {

    /** Stands in for a BlueMap API object with the two getWorld overloads the bridge may meet. */
    public static final class FakeApi {
        public String getWorld(UUID id) {
            return "by-uuid";
        }

        public String getWorld(Object platformWorld) {
            return "by-object";
        }

        public String getWorld(String name, int unused) {
            return "by-name";
        }
    }

    @Test
    public void nonUuidArgumentPicksTheObjectOverload() throws Exception {
        assertEquals("by-object", BlueMapIntegration.invoke(new FakeApi(), "getWorld", "world"));
    }

    @Test
    public void uuidArgumentPicksTheUuidOverload() throws Exception {
        assertEquals("by-uuid", BlueMapIntegration.invoke(new FakeApi(), "getWorld", UUID.randomUUID()));
    }

    @Test
    public void arityDecidesBetweenOverloadsWithTheSameName() throws Exception {
        assertEquals("by-name", BlueMapIntegration.invoke(new FakeApi(), "getWorld", "world", 3));
    }

    @Test(expected = NoSuchMethodException.class)
    public void unknownMethodFailsLoudlyInsteadOfSilently() throws Exception {
        BlueMapIntegration.invoke(new FakeApi(), "missing");
    }
}
