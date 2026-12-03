package com.arkflame.mineclans.services;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import com.arkflame.mineclans.services.UpgradesService.Funds;
import com.arkflame.mineclans.services.UpgradesService.PaymentSource;

public class UpgradesFundsAdversarialTest {

    @Test
    public void nonFiniteOrNonPositivePricesNeverChargeAnyAccount() {
        for (PaymentSource source : PaymentSource.values()) {
            for (double money : new double[] {0, -0.0, -5, Double.NaN, Double.POSITIVE_INFINITY,
                    Double.NEGATIVE_INFINITY}) {
                assertEquals(source + " " + money, Funds.NONE,
                        UpgradesService.chooseFunds(source, true, true, Double.MAX_VALUE, money));
            }
        }
    }

    @Test
    public void bankOnlyPaysWhenPermittedAndCovering() {
        assertEquals(Funds.BANK, UpgradesService.chooseFunds(PaymentSource.BANK, false, true, 100, 50));
        assertEquals(Funds.NONE, UpgradesService.chooseFunds(PaymentSource.BANK, true, false, 1e9, 5));
        assertEquals(Funds.NONE, UpgradesService.chooseFunds(PaymentSource.BANK, true, true, 49.99, 50));
    }

    @Test
    public void bothFallsBackToWalletOnlyForTheLeader() {
        assertEquals(Funds.BANK, UpgradesService.chooseFunds(PaymentSource.BOTH, false, true, 50, 50));
        assertEquals(Funds.NONE, UpgradesService.chooseFunds(PaymentSource.BOTH, false, true, 10, 50));
        assertEquals(Funds.WALLET, UpgradesService.chooseFunds(PaymentSource.BOTH, true, true, 10, 50));
        assertEquals(Funds.WALLET, UpgradesService.chooseFunds(PaymentSource.BOTH, true, false, 1e9, 5));
    }

    @Test
    public void playerSourceIsLeaderWalletOnly() {
        assertEquals(Funds.NONE, UpgradesService.chooseFunds(PaymentSource.PLAYER, false, true, 1e9, 5));
        assertEquals(Funds.WALLET, UpgradesService.chooseFunds(PaymentSource.PLAYER, true, true, 0, 5));
    }

    @Test
    public void unknownPaymentSourceFallsBackToPlayerWithWarning() {
        List<String> warnings = new ArrayList<>();
        UpgradesService.Definitions definitions = parse("payment-source: wallet\n", warnings);
        assertEquals(PaymentSource.PLAYER, definitions.paymentSource);
        assertTrue(warnings.toString(), warnings.stream().anyMatch(w -> w.contains("payment-source")));
    }

    @Test
    public void paymentSourceIsCaseAndWhitespaceTolerant() {
        assertEquals(PaymentSource.BANK, parse("payment-source: ' bank '\n", new ArrayList<>()).paymentSource);
    }

    @Test
    public void badMoneyNeverBecomesAPurchasableLevel() {
        List<String> warnings = new ArrayList<>();
        String yaml = "upgrades:\n  member_cap:\n    levels:\n"
                + "      - value: 6\n        requirements:\n          money: .nan\n";
        UpgradesService.Definitions definitions = parse(yaml, warnings);
        assertTrue(definitions.tiers.get(UpgradeType.MEMBER_CAP).isEmpty());
        assertTrue(warnings.toString(), warnings.stream().anyMatch(w -> w.contains("member_cap level 1")));
    }

    @Test
    public void negativeOrOverflowingLevelValuesAreRejected() {
        List<String> warnings = new ArrayList<>();
        String yaml = "upgrades:\n  power_cap:\n    levels:\n"
                + "      - value: -3\n        requirements:\n          money: 1\n";
        assertTrue(parse(yaml, warnings).tiers.get(UpgradeType.POWER_CAP).isEmpty());
        warnings.clear();
        yaml = "upgrades:\n  power_cap:\n    levels:\n"
                + "      - value: 2147483648\n        requirements:\n          money: 1\n";
        assertTrue(parse(yaml, warnings).tiers.get(UpgradeType.POWER_CAP).isEmpty());
        assertTrue(!warnings.isEmpty());
    }

    @Test
    public void baseMemberCapIsClampedToAtLeastOne() {
        assertEquals(1, parse("base_member_cap: 0\n", new ArrayList<>()).baseMembers);
        assertEquals(1, parse("base_member_cap: -40\n", new ArrayList<>()).baseMembers);
    }

    private static UpgradesService.Definitions parse(String yaml, List<String> warnings) {
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new StringReader(yaml));
        return UpgradesService.parse(config, warnings::add);
    }
}
