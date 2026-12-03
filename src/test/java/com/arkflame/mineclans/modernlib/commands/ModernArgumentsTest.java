package com.arkflame.mineclans.modernlib.commands;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ModernArgumentsTest {
    @Test
    public void handlesNullArgumentArrayAsEmpty() {
        ModernArguments arguments = new ModernArguments("f", null);

        assertFalse(arguments.hasArg());
        assertFalse(arguments.hasArg(0));
        assertNull(arguments.getText(0));
        assertArrayEquals(new String[0], arguments.getArgs(0));
    }

    @Test
    public void rejectsNegativeIndexesAndSlices() {
        ModernArguments arguments = new ModernArguments("f", new String[] { "list", "2" });

        assertFalse(arguments.hasArg(-1));
        assertNull(arguments.getText(-1));
        assertEquals(-1, arguments.getNumber(-1));
        assertEquals(-1.0, arguments.getDouble(-1), 0.0);
    }

    @Test
    public void slicesArgumentsStartingAtRequestedIndex() {
        ModernArguments arguments = new ModernArguments("f", new String[] { "list", "2" });

        assertTrue(arguments.hasArg(1));
        assertArrayEquals(new String[] { "2" }, arguments.getArgs(1));
    }
}
