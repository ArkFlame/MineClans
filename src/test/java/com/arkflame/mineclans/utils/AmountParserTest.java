package com.arkflame.mineclans.utils;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AmountParserTest {

    @Test
    public void acceptsPlainPositiveDecimals() {
        assertEquals(100.0, AmountParser.parse("100"), 0.0);
        assertEquals(12.5, AmountParser.parse("12.5"), 0.0);
        assertEquals(0.5, AmountParser.parse(".5"), 0.0);
        assertEquals(42.0, AmountParser.parse("  42  "), 0.0);
    }

    @Test
    public void refusesNegativeZeroAndSignedValues() {
        assertFalse(AmountParser.isValid("-5"));
        assertFalse(AmountParser.isValid("0"));
        assertFalse(AmountParser.isValid("0.00"));
        assertFalse(AmountParser.isValid("+5"));
    }

    @Test
    public void refusesNonFiniteWords() {
        assertFalse(AmountParser.isValid("NaN"));
        assertFalse(AmountParser.isValid("nan"));
        assertFalse(AmountParser.isValid("Infinity"));
        assertFalse(AmountParser.isValid("-Infinity"));
        assertFalse(AmountParser.isValid("infinity"));
    }

    @Test
    public void refusesJavaOnlyNumberSyntax() {
        assertFalse(AmountParser.isValid("5d"));
        assertFalse(AmountParser.isValid("5f"));
        assertFalse(AmountParser.isValid("0x10"));
        assertFalse(AmountParser.isValid("0x1p3"));
        assertFalse(AmountParser.isValid("1e9"));
        assertFalse(AmountParser.isValid("1E3"));
    }

    @Test
    public void refusesLocaleCommasAndGarbage() {
        assertFalse(AmountParser.isValid("1,5"));
        assertFalse(AmountParser.isValid("1,000"));
        assertFalse(AmountParser.isValid(""));
        assertFalse(AmountParser.isValid("   "));
        assertFalse(AmountParser.isValid(null));
        assertFalse(AmountParser.isValid("10 000"));
        assertFalse(AmountParser.isValid("abc"));
        assertFalse(AmountParser.isValid("1.2.3"));
        assertFalse(AmountParser.isValid("."));
    }

    @Test
    public void refusesHugeValuesBeyondTheDigitCap() {
        assertFalse(AmountParser.isValid("9999999999999999999999"));
        assertFalse(AmountParser.isValid(new String(new char[10_000]).replace('\0', '9')));
        assertTrue(AmountParser.isValid("999999999999999"));
    }

    @Test
    public void refusesLongTextWithoutParsingIt() {
        assertFalse(AmountParser.isValid("1" + new String(new char[10_000]).replace('\0', '0')));
    }

    @Test
    public void echoStripsColourCodesAndCapsLength() {
        assertEquals("kx", AmountParser.echo("&kx"));
        assertEquals("", AmountParser.echo(null));
        assertEquals(AmountParser.ECHO_LENGTH, AmountParser.echo(new String(new char[10_000]).replace('\0', 'x')).length());
        assertEquals("100%s{0}", AmountParser.echo("100%s{0}"));
    }

    @Test
    public void invalidInputReturnsNaNSoCallersCanTest() {
        assertTrue(Double.isNaN(AmountParser.parse("nope")));
        assertTrue(Double.isNaN(AmountParser.parse("-1")));
        // Regression: zero used to come back as 0.0 from parse while isValid refused it.
        assertTrue(Double.isNaN(AmountParser.parse("0")));
        assertTrue(Double.isNaN(AmountParser.parse("0.00")));
    }
}
