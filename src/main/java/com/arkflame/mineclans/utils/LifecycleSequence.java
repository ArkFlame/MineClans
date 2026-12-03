package com.arkflame.mineclans.utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Ordered, named stages for startup and shutdown.
 *
 * <p>Stages run in the order they were added. A {@link Criticality#OPTIONAL} stage that throws is reported through
 * the failure callback and the remaining stages still run. A {@link Criticality#REQUIRED} stage that throws is
 * reported the same way, then the sequence stops: no later stage runs and {@link Outcome#aborted()} is true. The
 * caller decides what an abort means (for MineClans, disabling the plugin, which runs the shutdown stages that apply
 * to whatever was started).
 */
public final class LifecycleSequence {

    /** Whether a stage failure stops the sequence. */
    public enum Criticality {
        /** A failure aborts the sequence; later stages do not run. */
        REQUIRED,
        /** A failure is reported and the sequence continues. */
        OPTIONAL
    }

    /** Receives the name of a stage that threw, its criticality and the error it threw. */
    public interface Failure {
        void stageFailed(String stage, Criticality criticality, Throwable error);
    }

    /** What happened during {@link #run(Failure)}. */
    public static final class Outcome {
        private final List<String> ran;
        private final List<String> failed;
        private final String abortedAt;

        private Outcome(List<String> ran, List<String> failed, String abortedAt) {
            this.ran = Collections.unmodifiableList(ran);
            this.failed = Collections.unmodifiableList(failed);
            this.abortedAt = abortedAt;
        }

        /** Stages whose body was started, in run order (including a stage that threw). */
        public List<String> ran() {
            return ran;
        }

        /** Stages that threw, in run order, optional and required alike. */
        public List<String> failed() {
            return failed;
        }

        /** True when a required stage threw and the later stages were skipped. */
        public boolean aborted() {
            return abortedAt != null;
        }

        /** The required stage that aborted the sequence, or {@code null} when it was not aborted. */
        public String abortedAt() {
            return abortedAt;
        }
    }

    private static final class Stage {
        final String name;
        final Criticality criticality;
        final Runnable body;

        Stage(String name, Criticality criticality, Runnable body) {
            this.name = name;
            this.criticality = criticality;
            this.body = body;
        }
    }

    private final List<Stage> stages = new ArrayList<>();

    /** Appends a stage whose failure aborts the sequence. */
    public LifecycleSequence required(String name, Runnable body) {
        return add(name, Criticality.REQUIRED, body);
    }

    /** Appends a stage whose failure is reported while the sequence continues. */
    public LifecycleSequence optional(String name, Runnable body) {
        return add(name, Criticality.OPTIONAL, body);
    }

    /** Stage names in run order. */
    public List<String> names() {
        List<String> names = new ArrayList<>(stages.size());
        for (Stage stage : stages) {
            names.add(stage.name);
        }
        return Collections.unmodifiableList(names);
    }

    /** Runs the stages in order until the list ends or a required stage throws. */
    public Outcome run(Failure onFailure) {
        List<String> ran = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        String abortedAt = null;
        for (Stage stage : stages) {
            ran.add(stage.name);
            try {
                stage.body.run();
            } catch (Throwable error) {
                failed.add(stage.name);
                if (onFailure != null) {
                    onFailure.stageFailed(stage.name, stage.criticality, error);
                }
                if (stage.criticality == Criticality.REQUIRED) {
                    abortedAt = stage.name;
                    break;
                }
            }
        }
        return new Outcome(ran, failed, abortedAt);
    }

    private LifecycleSequence add(String name, Criticality criticality, Runnable body) {
        if (name == null || body == null) {
            throw new IllegalArgumentException("stage name and body are required");
        }
        stages.add(new Stage(name, criticality, body));
        return this;
    }
}
