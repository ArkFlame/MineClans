package com.arkflame.mineclans.events;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.Test;

/**
 * The timer pass reads the current event while the command thread can clear it (stopCurrentEvent). The pass must
 * read the field once, so a clear between the null check and the use cannot throw on the timer thread.
 */
public class ClanEventSchedulerTickTest {

    private static ClanEvent event(String name) {
        ClanEvent event = new ClanEvent(
                new EventConfig(name, "test", Collections.emptyMap(), Collections.emptyList(), 0));
        event.setActive(true);
        return event;
    }

    @Test
    public void tickSurvivesCommandThreadClearingTheCurrentEvent() throws Exception {
        ClanEventScheduler scheduler = new ClanEventScheduler(10, 10, false);
        ClanEvent active = event("current");
        // Far-future start and finish, so the pass takes the no-op countdown branch and never reaches Bukkit.
        scheduler.setNextEvent(event("next"));
        scheduler.updateNextEventTime();
        scheduler.updateEventFinishTime();

        AtomicBoolean running = new AtomicBoolean(true);
        Thread commandThread = new Thread(() -> {
            while (running.get()) {
                scheduler.setEvent(null);
                scheduler.setEvent(active);
            }
        });
        commandThread.start();
        try {
            for (int i = 0; i < 200_000; i++) {
                scheduler.tick(1_000L);
            }
        } finally {
            running.set(false);
            commandThread.join();
        }
        // Reaching here means no pass threw. A NullPointerException from a second read would fail the test.
    }
}
