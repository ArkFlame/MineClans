package com.arkflame.mineclans.commands;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Permission nodes that gate top-level {@code /f} subcommands. Pure constants and a lookup table with no Bukkit
 * state, so {@link FactionsCommand} registration and the permission test read the same source of truth.
 */
public final class CommandPermissions {
    public static final String ADMIN = "mineclans.admin";
    public static final String ADMIN_AUDIT = "mineclans.admin.audit";
    public static final String ADMIN_DELETE = "mineclans.admin.delete";
    public static final String ADMIN_COOLDOWN = "mineclans.admin.cooldown";
    public static final String GOD = "mineclans.god";
    public static final String FLY = "mineclans.fly";
    public static final String UPGRADES = "mineclans.upgrades";

    /** Subcommand name to the node that gates it. Subcommands absent from this table are open to every player. */
    private static final Map<String, String> GATES;

    /** Nodes that are staff powers: they must default to op and never to true. */
    public static final Set<String> OPERATOR_NODES = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            ADMIN, ADMIN_AUDIT, ADMIN_DELETE, ADMIN_COOLDOWN, GOD, FLY)));

    static {
        Map<String, String> gates = new LinkedHashMap<>();
        gates.put("delete", ADMIN_DELETE);
        gates.put("cooldown", ADMIN_COOLDOWN);
        gates.put("god", GOD);
        gates.put("fly", FLY);
        gates.put("upgrades", UPGRADES);
        GATES = Collections.unmodifiableMap(gates);
    }

    private CommandPermissions() {
    }

    /**
     * The node that gates {@code subcommand}, or {@code null} when the subcommand is open to every player.
     * Callers pass the primary name, never an alias.
     */
    public static String gateFor(String subcommand) {
        return GATES.get(subcommand);
    }

    /** Every gated subcommand, in registration order. */
    public static Set<String> gatedSubcommands() {
        return GATES.keySet();
    }
}
