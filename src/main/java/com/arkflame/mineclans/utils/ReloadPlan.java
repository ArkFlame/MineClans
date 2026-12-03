package com.arkflame.mineclans.utils;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The ordered stages of {@code /mineclans reload}, built on {@link LifecycleSequence}. Pure Java, so the order and
 * the failure rules can be tested without a server. The stages run in this order:
 *
 * <ol>
 * <li>{@link #CONFIG} (required): re-read the configuration and messages and re-cache hot values. A failure here
 * aborts the reload, because nothing after it can use half-read settings.</li>
 * <li>{@link #CATALOGS} (optional): languages, upgrades, clan levels, quests, perks and webhooks.</li>
 * <li>{@link #PRESENTATION} (optional): holograms, sounds, buffs, clan events and the event timings.</li>
 * <li>{@link #FEATURES} (optional): feature-gated listeners, chat settings and chunk protection.</li>
 * <li>{@link #TASKS} (optional): start or stop periodic tasks whose toggle or timing changed.</li>
 * </ol>
 *
 * An optional stage that throws is reported and the later stages still run.
 */
public final class ReloadPlan {
    public static final String CONFIG = "config";
    public static final String CATALOGS = "catalogs";
    public static final String PRESENTATION = "presentation";
    public static final String FEATURES = "features";
    public static final String TASKS = "tasks";

    /** Every stage name in run order. */
    public static final List<String> STAGES = Collections.unmodifiableList(
            Arrays.asList(CONFIG, CATALOGS, PRESENTATION, FEATURES, TASKS));

    private ReloadPlan() {
    }

    /**
     * Builds the reload sequence from one body per stage. Every stage needs exactly one body: a missing or unknown
     * name is a programming error and is rejected up front rather than silently skipped.
     *
     * @throws IllegalArgumentException when a stage has no body or a body names an unknown stage
     */
    public static LifecycleSequence build(Map<String, Runnable> bodies) {
        for (String stage : STAGES) {
            if (bodies.get(stage) == null) {
                throw new IllegalArgumentException("no body for reload stage " + stage);
            }
        }
        for (String name : bodies.keySet()) {
            if (!STAGES.contains(name)) {
                throw new IllegalArgumentException("unknown reload stage " + name);
            }
        }
        LifecycleSequence sequence = new LifecycleSequence().required(CONFIG, bodies.get(CONFIG));
        for (String stage : STAGES.subList(1, STAGES.size())) {
            sequence.optional(stage, bodies.get(stage));
        }
        return sequence;
    }
}
