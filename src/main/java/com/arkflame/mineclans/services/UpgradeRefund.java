package com.arkflame.mineclans.services;

import java.util.UUID;

/**
 * Money and items owed back to a player after an upgrade could not be saved. The items are an opaque
 * YAML payload so this type stays free of Bukkit and database classes.
 */
public final class UpgradeRefund {
    /** Where the charged money came from, which decides where it goes back. */
    public enum Funds {
        /** The player's Vault wallet, paid out when the player next joins. */
        WALLET,
        /** The clan bank, paid out to the faction balance. */
        CLAN_BANK
    }

    public final String id;
    public final UUID playerId;
    public final UUID factionId;
    public final Funds funds;
    public final double money;
    public final String items;

    public UpgradeRefund(String id, UUID playerId, UUID factionId, Funds funds, double money, String items) {
        this.id = id;
        this.playerId = playerId;
        this.factionId = factionId;
        this.funds = funds;
        this.money = money;
        this.items = items == null ? "" : items;
    }

    public static UpgradeRefund create(UUID playerId, UUID factionId, Funds funds, double money, String items) {
        return new UpgradeRefund(UUID.randomUUID().toString(), playerId, factionId, funds, money, items);
    }
}
