package com.arkflame.mineclans.events;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.bukkit.ChatColor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.Bukkit;

import com.arkflame.mineclans.MineClans;
import com.arkflame.mineclans.modernlib.utils.Sounds;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;
import com.arkflame.mineclans.utils.DurationFormat;
import com.arkflame.mineclans.utils.Titles;

public final class ClanEventScheduler {
    // Current event. Written by the command thread and read by the timer, so it is volatile. The timer must read it
    // once into a local (see tick) because another thread can null it between two reads.
    private volatile ClanEvent event = null;

    // Next event (same threading rules as event)
    private volatile ClanEvent nextEvent = null;

    // Current time updated by the timer each second
    private volatile long currentTime = 0;

    // Event start time
    private volatile long nextEventTime = 0;

    // Event finish time
    private volatile long eventFinishTime = 0;

    // Interval in minutes
    private int interval;

    // Time limit in minutes
    private int timeLimit;

    // Task reference for canceling if needed
    private ScheduledTaskHandle eventTask;

    // Preset name to the time its schedule period started (first seen, or its last start). Timer thread only.
    private final Map<String, Long> scheduledSeenAt = new ConcurrentHashMap<>();

    public ClanEventScheduler(int interval, int timeLimit) {
        this(interval, timeLimit, true);
    }

    /** startTimer=false builds the scheduler without the repeating task, so tests can drive {@link #tick}. */
    ClanEventScheduler(int interval, int timeLimit, boolean startTimer) {
        this.interval = interval;
        this.timeLimit = timeLimit;
        if (startTimer) {
            runTimer();
        }
    }

    /** Applies reloaded timings; the running timer picks them up on its next tick. */
    public synchronized void reload(int interval, int timeLimit) {
        this.interval = interval;
        this.timeLimit = timeLimit;
    }

    public void updateNextEventTime() {
        nextEventTime = EventTiming.nextEventTime(currentTime, interval);
    }

    public void updateEventFinishTime() {
        eventFinishTime = EventTiming.eventFinishTime(currentTime, timeLimit);
    }

    public void runTimer() {
        FileConfiguration cfg = MineClans.getInstance().getConfig();
        if (!cfg.getBoolean("events.enabled")) {
            return;
        }
        cancel();
        if (MineClans.scheduler() == null) {
            return;
        }
        eventTask = MineClans.scheduler().runTaskTimerAsync(
                () -> tick(System.currentTimeMillis()), 20L, 20L); // Run every second (20 ticks)
    }

    /**
     * One timer pass. Every shared field is read into a local once, so a concurrent setEvent(null) between two reads
     * cannot turn into a NullPointerException here.
     */
    void tick(long now) {
        currentTime = now;

        ClanEvent current = event;
        if (current != null) {
            // Check if event is active, if not, finish the event
            if (!current.isActive()) {
                finishEvent();
            } else if (now > eventFinishTime) {
                // Check if time limit passed
                current.finish(null);
            }
            return;
        }

        ClanEvent next = nextEvent;
        if (next == null) {
            // Schedule the next event
            scheduleNextEvent();
        } else if (now >= nextEventTime) {
            // Check if next event is scheduled and it's time to start
            startEvent();
        } else {
            // Countdown
            handleCountdown(nextEventTime - now);
        }
    }

    private void handleCountdown(long timeLeft) {
        ClanEvent next = nextEvent;
        if (next == null) {
            return;
        }
        // Capture the name now: the title lambda runs later on a region thread, after the timer may have started
        // the event and cleared nextEvent.
        String eventName = next.getName();
        int secondsLeft = (int) Math.ceil(timeLeft / 1000.0);
        ChatColor color;

        // Determine the color based on the time left
        if (secondsLeft > 10) {
            color = ChatColor.GREEN;
        } else if (secondsLeft > 3) {
            color = ChatColor.YELLOW;
        } else {
            color = ChatColor.RED;
        }

        // Only show countdown messages for specific intervals
        if (secondsLeft == 60 || secondsLeft == 30 ||
                secondsLeft == 10 || secondsLeft <= 5) {

            String title = color + String.valueOf(secondsLeft);
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (player == null || !player.isOnline()) {
                    continue;
                }
                MineClans.runForEntity(player, () -> {
                    Titles.sendTitle(player, title, ChatColor.YELLOW + eventName, 0, 20, 0);
                    Sounds.play(player, 1.0f, 1.0f, "CLICK");
                });
            }
        }
    }

    private void scheduleNextEvent() {
        updateNextEventTime();
        Map<String, EventConfig> configs = MineClans.getInstance().getClanEventManager().getEventConfigs();
        EventConfig due = dueScheduledEvent(configs, currentTime);
        nextEvent = due != null ? RandomEventFactory.createEventFromConfig(due)
                : RandomEventFactory.createRandomEvent(configs);
    }

    /**
     * The first preset whose {@code schedule.every-minutes} period has passed since its last start, or null. A preset
     * seen for the first time counts from that moment, so a scheduled preset does not start the instant the server boots.
     * It starts at the next gap between events after it becomes due.
     */
    EventConfig dueScheduledEvent(Map<String, EventConfig> configs, long now) {
        for (EventConfig config : configs.values()) {
            if (config.getScheduleEveryMinutes() <= 0) {
                continue;
            }
            long since = scheduledSeenAt.computeIfAbsent(config.getName(), key -> now);
            if (EventTiming.scheduledDue(since, config.getScheduleEveryMinutes(), now)) {
                return config;
            }
        }
        return null;
    }

    public void finishEvent() {
        // Reset current event
        event = null;

        // Schedule the next event
        scheduleNextEvent();
    }

    public void startEvent() {
        ClanEvent started = nextEvent;
        if (started == null) {
            return;
        }
        event = started;
        nextEvent = null;
        updateEventFinishTime();
        scheduledSeenAt.put(started.getConfig().getName(), currentTime);

        // Handle event starting logic here (e.g., announcements). Use the local, not the field: setEvent(null) on the
        // command thread may already have cleared it.
        started.startEvent();

        // Schedule the next event
        //scheduleNextEvent();
    }

    public void cancel() {
        if (eventTask != null) {
            eventTask.cancel();
            eventTask = null;
        }
    }

    public ClanEvent getEvent() {
        return event;
    }

    public ClanEvent getNextEvent() {
        return nextEvent;
    }

    public long getTimeLeft() {
        long timeLeft;
        if (event != null) {
            // Time left for current event
            timeLeft = eventFinishTime - currentTime;
        } else {
            // Time left for next event
            timeLeft = nextEventTime - currentTime;
        }
        return Math.max(0L, timeLeft);
    }

    public String getTimeLeftFormatted() {
        return DurationFormat.clock(getTimeLeft(), "H", "M", "S");
    }

    public void setEvent(ClanEvent event) {
        this.event = event;
    }

    /** Test seam: schedules a specific next event without the random factory. */
    void setNextEvent(ClanEvent next) {
        this.nextEvent = next;
    }
}
