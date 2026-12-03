package com.arkflame.mineclans.scheduler;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * Keeps the named, cancellable tasks of the plugin so start, stop and shutdown do not depend on
 * per-field null or flag checks. Pure Java: it never touches Bukkit, so the lifecycle rules can be
 * tested without a server.
 *
 * <ul>
 * <li>{@link #start} is idempotent: a name that is already running is left alone.</li>
 * <li>{@link #stop} cancels one task and forgets it; stopping an unknown name does nothing.</li>
 * <li>{@link #cancelAll} cancels everything in start order and leaves the registry empty, so a
 * reload can start the tasks again exactly once.</li>
 * </ul>
 */
public final class TaskRegistry {
    private final Map<String, ScheduledTaskHandle> running = new LinkedHashMap<>();
    /** Config fingerprint each task was started with, set only by {@link #restartIfChanged}. */
    private final Map<String, Object> fingerprints = new HashMap<>();

    /**
     * Starts the named task, or restarts it when its config fingerprint changed since it was started. An
     * unchanged running task is left alone, so a reload never resets a timer whose settings did not change.
     *
     * @return true when this call started (or restarted) the task
     */
    public synchronized boolean restartIfChanged(String name, Object fingerprint, Supplier<ScheduledTaskHandle> starter) {
        if (running.containsKey(name) && Objects.equals(fingerprints.get(name), fingerprint)) {
            return false;
        }
        stop(name);
        start(name, starter);
        fingerprints.put(name, fingerprint);
        return true;
    }

    /**
     * Starts the named task unless it is already running. {@code starter} is called only when the
     * name is free; a {@code null} handle is recorded as a no-op so the name still counts as running.
     *
     * @return true when this call started the task
     */
    public synchronized boolean start(String name, Supplier<ScheduledTaskHandle> starter) {
        if (running.containsKey(name)) {
            return false;
        }
        ScheduledTaskHandle handle = starter.get();
        running.put(name, handle == null ? ScheduledTaskHandle.noop() : handle);
        return true;
    }

    /** Cancels the named task and forgets it. Returns true when a task was running. */
    public synchronized boolean stop(String name) {
        ScheduledTaskHandle handle = running.remove(name);
        fingerprints.remove(name);
        if (handle == null) {
            return false;
        }
        handle.cancel();
        return true;
    }

    public synchronized boolean isRunning(String name) {
        return running.containsKey(name);
    }

    public synchronized int size() {
        return running.size();
    }

    /** Cancels every running task in start order and empties the registry. */
    public void cancelAll() {
        List<ScheduledTaskHandle> handles;
        synchronized (this) {
            handles = new ArrayList<>(running.values());
            running.clear();
            fingerprints.clear();
        }
        for (ScheduledTaskHandle handle : handles) {
            handle.cancel();
        }
    }
}
