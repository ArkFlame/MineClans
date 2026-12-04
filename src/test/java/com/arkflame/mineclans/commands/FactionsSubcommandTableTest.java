package com.arkflame.mineclans.commands;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import com.arkflame.mineclans.commands.FactionsSubcommands.Subcommand;

/**
 * Pins the config feature each {@code /f} subcommand and alias is switched by, and that aliases share one entry.
 * The expected values are the ones the table had before it moved out of {@link FactionsCommand}.
 */
public class FactionsSubcommandTableTest {

    private static Subcommand entry(String name) {
        Subcommand command = FactionsSubcommands.COMMANDS.get(name);
        assertNotNull("no subcommand for " + name, command);
        return command;
    }

    @Test
    public void featureGatesMatchTheirFeatureSwitches() {
        assertEquals("chat", entry("chat").feature);
        assertEquals("chat", entry("tl").feature);
        assertEquals("bank", entry("deposit").feature);
        assertEquals("bank", entry("bank").feature);
        assertEquals("buffs", entry("buff").feature);
        assertEquals("events", entry("events").feature);
        assertEquals("power", entry("power").feature);
        assertEquals("extras", entry("motd").feature);
        assertEquals("requests", entry("accept").feature);
        assertEquals("mute", entry("mute").feature);
        assertEquals("relations", entry("enemy").feature);
        assertEquals("autoclaim", entry("autoclaim").feature);
        assertEquals("trust", entry("untrust").feature);
        assertEquals("rename", entry("rename").feature);
        assertEquals("claims", entry("claim").feature);
        assertEquals("claims", entry("mapmode").feature);
        assertEquals("upgrades", entry("upgrades").feature);
    }

    @Test
    public void ungatedCommandsHaveNoFeatureSwitch() {
        assertNull(entry("help").feature);
        assertNull(entry("create").feature);
        assertNull(entry("god").feature);
        assertNull(entry("lang").feature);
    }

    @Test
    public void aliasesShareTheCommandEntryOfTheirName() {
        assertSame(entry("deposit"), entry("d"));
        assertSame(entry("withdraw"), entry("w"));
        assertSame(entry("who"), entry("info"));
        assertSame(entry("tpclaim"), entry("claimtp"));
        assertSame(entry("relationaccept"), entry("acceptrelation"));
        assertEquals("rejoin-cooldown", entry("cooldown").feature);
    }

    @Test
    public void unknownNamesAreNotInTheTable() {
        assertNull(FactionsSubcommands.COMMANDS.get("no-such-subcommand"));
    }
}
