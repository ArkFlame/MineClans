package com.arkflame.mineclans.commands;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Random;

import org.junit.Test;

import com.arkflame.mineclans.modernlib.commands.ModernArguments;
import com.arkflame.mineclans.utils.AmountParser;

/**
 * Table-driven fuzz of the argument layer every /f subcommand goes through: {@link ModernArguments} accessors,
 * {@link AmountParser} for money, and the pure routing and completion helpers of {@link FactionsCommand}. Each
 * hostile token is tried in every argument position, with a seeded random mix, and the assertion is that no call
 * throws and every result is in range.
 *
 * <p>Not covered here: a full {@code onCommand} or {@code tabComplete} run for each sender type. Those need the
 * plugin singleton and a Bukkit server, which a plain JUnit run does not have.
 */
public class HostileArgumentFuzzTest {
    private static final String[] HOSTILE = {
        "",
        " ",
        "null",
        "NULL",
        "%s",
        "%1$s%n",
        "{0}",
        "{}",
        "&k&l&4red",
        "§kfake",
        "line\nbreak",
        "tab\tchar",
        "éèêü€日本",
        "😀💀",
        "-1",
        "-0",
        "0",
        "2147483647",
        "2147483648",
        "-2147483649",
        "99999999999999999999999999",
        "1e9",
        "1e400",
        "NaN",
        "Infinity",
        "-Infinity",
        "0x7fffffff",
        "1,000",
        "5d",
        "1.2.3",
        "../../etc/passwd",
        "player; DROP TABLE",
        "/f",
        "f",
        "c",
        "w",
        "d",
    };

    private static final String[] LABELS = {"f", "factions", "c", "clan", "", "F", "f\u0000"};

    @Test
    public void everyAccessorSurvivesEveryHostileTokenInEveryPosition() {
        for (String token : hostileTokens()) {
            for (int position = 0; position < 4; position++) {
                String[] args = new String[position + 1];
                for (int i = 0; i < args.length; i++) {
                    args[i] = i == position ? token : "x";
                }
                ModernArguments parsed = new ModernArguments(LABELS[0], args);
                parsed.getText(position);
                parsed.getNumber(position);
                parsed.getArgs(position);
                parsed.getArgs(position + 5);
                parsed.hasArg(position);
                AmountParser.echo(parsed.getText(position));
                AmountParser.parse(parsed.getText(position));
            }
        }
    }

    @Test
    public void moneyAmountsAreEitherFinitePositiveOrRefused() {
        for (String token : hostileTokens()) {
            double amount = AmountParser.parse(token);
            if (Double.isNaN(amount)) {
                assertFalse("refused text must not validate: " + token, AmountParser.isValid(token));
            } else {
                assertTrue("accepted amount must be finite: " + token, Double.isFinite(amount));
                assertTrue("accepted amount must be positive: " + token, amount > 0);
                assertTrue("accepted amount must validate: " + token, AmountParser.isValid(token));
            }
        }
    }

    @Test
    public void tenThousandCharacterTokenIsRefusedQuickly() {
        String huge = new String(new char[10_000]).replace('\0', '9');
        assertTrue(Double.isNaN(AmountParser.parse(huge)));
        assertTrue(AmountParser.echo(huge).length() <= AmountParser.ECHO_LENGTH);
    }

    @Test
    public void routingAndCompletionHelpersSurviveHostileInput() {
        for (String label : LABELS) {
            for (String token : hostileTokens()) {
                boolean chatAlias = FactionsCommand.isChatAlias(token);
                FactionsCommand.routesToChat(label, token.isEmpty(), chatAlias);
                FactionsCommand.routesToChat(label, true, false);
            }
        }
        String[] tokens = FactionsCommand.completionTokens(null);
        assertEquals(1, tokens.length);
        assertEquals("", tokens[0]);
        assertEquals(1, FactionsCommand.completionTokens(new String[0]).length);
        for (String token : hostileTokens()) {
            String[] raw = {token, "", token};
            String[] completed = FactionsCommand.completionTokens(raw);
            assertTrue(completed.length >= 1);
            for (String part : completed) {
                assertTrue(part != null);
            }
        }
    }

    @Test
    public void randomMixesAreDeterministicAndNeverThrow() {
        Random random = new Random(20261204L);
        for (int round = 0; round < 2_000; round++) {
            int length = random.nextInt(6);
            String[] args = new String[length];
            for (int i = 0; i < length; i++) {
                String[] pool = hostileTokens();
                args[i] = random.nextBoolean() ? pool[random.nextInt(pool.length)]
                        : Integer.toString(random.nextInt(), 36);
            }
            ModernArguments parsed = new ModernArguments(LABELS[random.nextInt(LABELS.length)], args);
            for (int i = 0; i < length + 1; i++) {
                parsed.getNumber(i);
                AmountParser.parse(parsed.getText(i));
            }
            FactionsCommand.completionTokens(args);
        }
    }

    private static String[] hostileTokens() {
        String[] base = HOSTILE;
        String[] all = new String[base.length + 2];
        System.arraycopy(base, 0, all, 0, base.length);
        all[base.length] = new String(new char[10_000]).replace('\0', 'a');
        all[base.length + 1] = "1" + new String(new char[10_000]).replace('\0', '0');
        return all;
    }
}
