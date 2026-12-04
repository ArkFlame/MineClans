package com.arkflame.mineclans.listeners;

import java.util.EnumSet;

/**
 * An immutable snapshot of every protection toggle, grant and trust state the listener reads on its event path. The
 * listener swaps in a new snapshot on reload, so a handler never sees a half-applied configuration.
 */
final class ProtectionSettings {

    final boolean protectExplosions;
    final boolean protectPistons;
    final boolean protectFluids;
    final boolean protectFire;
    final boolean protectHoppers;
    final boolean protectDispensers;
    final boolean protectHangings;
    final boolean protectAnimals;
    final boolean protectArmorStands;
    final boolean protectVehicles;
    final boolean protectFarmland;
    final boolean protectEnderPearls;
    /** protections.entity-block-change: endermen, withers, ender dragons and ravagers cannot change claimed blocks. */
    final boolean protectEntityBlockChange;
    /** protections.entity-placement: armor stands, end crystals and vehicles cannot be placed by outsiders. */
    final boolean protectEntityPlacement;
    /** Allies' and truce partners' grants from protection.yml; NONE when the feature is off. */
    final ProtectionRules.Grants grants;
    /** trust.yml actions a per-player trust grant covers; empty when trust is off. */
    final EnumSet<ProtectionRules.Capability> trustActions;
    /** The three precomputed trust states for {@link #trustActions}, so the event path allocates nothing for trust. */
    final ProtectionRules.Trust[] trustStates;
    /** protection.yml {@code ender-chest-in-foreign-claims}: opening an ender chest in a foreign claim is allowed. */
    final boolean enderChestInForeignClaims;

    /** Reads every value once, in the same order the listener always has. Safe to call from any thread. */
    ProtectionSettings(ChunkProtectionListener.Settings settings) {
        this.protectExplosions = settings.flag("explosions");
        this.protectPistons = settings.flag("pistons");
        this.protectFluids = settings.flag("fluids");
        this.protectFire = settings.flag("fire");
        this.protectHoppers = settings.flag("hoppers");
        this.protectDispensers = settings.flag("dispensers");
        this.protectHangings = settings.flag("hangings");
        this.protectAnimals = settings.flag("animals");
        this.protectArmorStands = settings.flag("armor-stands");
        this.protectVehicles = settings.flag("vehicles");
        this.protectFarmland = settings.flag("farmland");
        this.protectEnderPearls = settings.flag("ender-pearls");
        this.protectEntityBlockChange = settings.flag("entity-block-change");
        this.protectEntityPlacement = settings.flag("entity-placement");
        this.grants = settings.grants();
        this.trustActions = settings.trustActions();
        this.trustStates = ProtectionRules.Trust.states(trustActions);
        this.enderChestInForeignClaims = settings.enderChestInForeignClaims();
    }
}
