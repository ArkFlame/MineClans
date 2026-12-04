package com.arkflame.mineclans.listeners;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * The order in which {@code MineClans.enableListenersStage} registers its listeners, and which of them a configuration
 * switches on. Each name is a step the plugin runs in order. No Bukkit types here, so the order is a plain unit test.
 * A step that is always on still checks its own toggle inside the step (for example the structure growth guard), so
 * this plan only fixes the order and the switches read at enable time.
 */
public final class ListenerPlan {

    public static final String STRUCTURE_GROWTH_GUARD = "StructureGrowthGuard";
    public static final String PROJECTILE_PROTECTION_GUARD = "ProjectileProtectionGuard";
    public static final String LECTERN_PROTECTION_GUARD = "LecternProtectionGuard";
    public static final String RESPAWN_HOME = "RespawnHome";
    public static final String AUTO_CLAIM = "AutoClaim";
    public static final String HOMES_CLICK_TRACKER = "HomesClickTracker";
    public static final String EXTRAS = "Extras";
    public static final String MUTE = "Mute";
    public static final String AUDIT_EVENTS = "AuditEvents";
    public static final String FRIENDLY_FIRE = "FriendlyFire";
    public static final String INVENTORY_CLICK = "InventoryClick";
    public static final String PLAYER_JOIN = "PlayerJoin";
    public static final String PLAYER_KILL = "PlayerKill";
    public static final String PLAYER_MOVE = "PlayerMove";
    public static final String PLAYER_QUIT = "PlayerQuit";
    public static final String PLAYTIME_TRACKER = "PlaytimeTracker";
    public static final String PLAYER_TELEPORT = "PlayerTeleport";
    public static final String MENU = "Menu";
    public static final String MENU_LIFECYCLE = "MenuLifecycle";
    public static final String DYNMAP = "Dynmap";
    public static final String FACTION_BENEFITS = "FactionBenefits";
    public static final String QUEST = "Quest";
    public static final String WEBHOOK = "Webhook";

    /** Every step name in registration order, with every switch on. */
    public static final List<String> ALL = Collections.unmodifiableList(Arrays.asList(
            STRUCTURE_GROWTH_GUARD, PROJECTILE_PROTECTION_GUARD, LECTERN_PROTECTION_GUARD, RESPAWN_HOME,
            AUTO_CLAIM, HOMES_CLICK_TRACKER, EXTRAS, MUTE, AUDIT_EVENTS, FRIENDLY_FIRE, INVENTORY_CLICK, PLAYER_JOIN,
            PLAYER_KILL, PLAYER_MOVE, PLAYER_QUIT, PLAYTIME_TRACKER, PLAYER_TELEPORT, MENU, MENU_LIFECYCLE, DYNMAP,
            FACTION_BENEFITS, QUEST, WEBHOOK));

    private ListenerPlan() {
    }

    /**
     * The steps to run, in order, for the switches read at enable time. {@code autoClaimOn} gates the auto-claim
     * listener and its homes click tracker, {@code extrasOn} gates the extras listener, and {@code dynmapPresent} gates
     * the Dynmap integration (its listener is registered only when the integration object exists).
     */
    public static List<String> plan(boolean autoClaimOn, boolean extrasOn, boolean dynmapPresent) {
        List<String> steps = new ArrayList<>(ALL.size());
        for (String step : ALL) {
            if (AUTO_CLAIM.equals(step) || HOMES_CLICK_TRACKER.equals(step)) {
                if (autoClaimOn) {
                    steps.add(step);
                }
            } else if (EXTRAS.equals(step)) {
                if (extrasOn) {
                    steps.add(step);
                }
            } else if (DYNMAP.equals(step)) {
                if (dynmapPresent) {
                    steps.add(step);
                }
            } else {
                steps.add(step);
            }
        }
        return Collections.unmodifiableList(steps);
    }
}
