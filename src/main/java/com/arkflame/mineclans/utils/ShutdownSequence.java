package com.arkflame.mineclans.utils;

import java.util.List;

/**
 * Ordered, named shutdown stages. Every stage is optional: a stage that throws is reported through the failure
 * callback and the remaining stages still run, so one broken component cannot leave the database pool open or the
 * durable state unflushed. Built on {@link LifecycleSequence}.
 */
public final class ShutdownSequence {

    /** Receives the name of a stage that threw and the error it threw. */
    public interface Failure {
        void stageFailed(String stage, Throwable error);
    }

    private final LifecycleSequence sequence = new LifecycleSequence();

    /** Appends a named stage. Returns this sequence so stages can be chained. */
    public ShutdownSequence stage(String name, Runnable body) {
        sequence.optional(name, body);
        return this;
    }

    /** Stage names in run order. */
    public List<String> names() {
        return sequence.names();
    }

    /**
     * Runs every stage in order. Returns the names of the stages that threw, in run order (empty when all
     * stages succeeded).
     */
    public List<String> run(Failure onFailure) {
        return sequence.run((stage, criticality, error) -> {
            if (onFailure != null) {
                onFailure.stageFailed(stage, error);
            }
        }).failed();
    }
}
