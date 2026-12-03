package com.arkflame.mineclans.utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Ordered, named shutdown stages. Stages run in the order they were added. A stage that throws is reported
 * through the failure callback and the remaining stages still run, so one broken component cannot leave the
 * database pool open or the durable state unflushed.
 */
public final class ShutdownSequence {

    /** Receives the name of a stage that threw and the error it threw. */
    public interface Failure {
        void stageFailed(String stage, Throwable error);
    }

    private final List<String> names = new ArrayList<>();
    private final List<Runnable> stages = new ArrayList<>();

    /** Appends a named stage. Returns this sequence so stages can be chained. */
    public ShutdownSequence stage(String name, Runnable body) {
        if (name == null || body == null) {
            throw new IllegalArgumentException("stage name and body are required");
        }
        names.add(name);
        stages.add(body);
        return this;
    }

    /** Stage names in run order. */
    public List<String> names() {
        return Collections.unmodifiableList(names);
    }

    /**
     * Runs every stage in order. Returns the names of the stages that threw, in run order (empty when all
     * stages succeeded).
     */
    public List<String> run(Failure onFailure) {
        List<String> failed = new ArrayList<>();
        for (int i = 0; i < stages.size(); i++) {
            try {
                stages.get(i).run();
            } catch (Throwable error) {
                failed.add(names.get(i));
                if (onFailure != null) {
                    onFailure.stageFailed(names.get(i), error);
                }
            }
        }
        return failed;
    }
}
