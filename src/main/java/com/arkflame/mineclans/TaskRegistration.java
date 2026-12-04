package com.arkflame.mineclans;

import java.util.function.Supplier;

import com.arkflame.mineclans.events.ClanEventScheduler;
import com.arkflame.mineclans.modernlib.config.ConfigWrapper;
import com.arkflame.mineclans.scheduler.ScheduledTaskHandle;
import com.arkflame.mineclans.scheduler.TaskRegistry;
import com.arkflame.mineclans.services.ConfigService;
import com.arkflame.mineclans.tasks.BuffExpireTask;
import com.arkflame.mineclans.tasks.ClaimedChunksParticleTask;
import com.arkflame.mineclans.tasks.PerkTask;
import com.arkflame.mineclans.tasks.PowerTask;

/**
 * Starts or stops the periodic tasks whose feature toggles changed. {@link MineClans} calls this on every enable and
 * reload. The starts and stops go through {@link Sink} and the toggles and timings through {@link Settings}, so the
 * registration order and arguments can be recorded in a unit test without a running server.
 */
final class TaskRegistration {
    private TaskRegistration() {
    }

    /** Where task starts and stops go. Production uses {@link TaskRegistry}; tests record the calls. */
    interface Sink {
        boolean restartIfChanged(String name, Object fingerprint, Supplier<ScheduledTaskHandle> starter);

        boolean start(String name, Supplier<ScheduledTaskHandle> starter);

        boolean stop(String name);
    }

    /** Feature toggles and the config.yml values read by the task timings. */
    interface Settings {
        boolean isEnabled(String feature);

        int getInt(String path, int fallback);
    }

    static Sink sinkFor(TaskRegistry registry) {
        return new Sink() {
            @Override
            public boolean restartIfChanged(String name, Object fingerprint, Supplier<ScheduledTaskHandle> starter) {
                return registry.restartIfChanged(name, fingerprint, starter);
            }

            @Override
            public boolean start(String name, Supplier<ScheduledTaskHandle> starter) {
                return registry.start(name, starter);
            }

            @Override
            public boolean stop(String name) {
                return registry.stop(name);
            }
        };
    }

    /** The clan-event timer as the sync needs it. Production wraps {@link ClanEventScheduler}. */
    interface ClanEvents {
        void runTimer();

        void cancel();
    }

    static ClanEvents clanEventsFor(ClanEventScheduler scheduler) {
        if (scheduler == null) return null;
        return new ClanEvents() {
            @Override
            public void runTimer() {
                scheduler.runTimer();
            }

            @Override
            public void cancel() {
                scheduler.cancel();
            }
        };
    }

    static Settings settingsFor(ConfigService service, ConfigWrapper config) {
        return new Settings() {
            @Override
            public boolean isEnabled(String feature) {
                return service.isEnabled(feature);
            }

            @Override
            public int getInt(String path, int fallback) {
                return config.getInt(path, fallback);
            }
        };
    }

    /**
     * Starts or stops the periodic tasks whose feature toggles changed. Reload calls this on every run, so each task
     * is restarted only when its toggle or timing changed; an unchanged task keeps its timer.
     */
    static void sync(Sink tasks, Settings settings, ClanEvents clanEvents) {
        if (clanEvents != null) {
            if (settings.isEnabled("events")) {
                String timing = settings.getInt("events.interval", 25) + "|" + settings.getInt("events.time-limit", 5);
                tasks.restartIfChanged(MineClans.CLAN_EVENT_TASK, timing, () -> {
                    clanEvents.runTimer();
                    return clanEvents::cancel;
                });
            } else {
                tasks.stop(MineClans.CLAN_EVENT_TASK);
            }
        }
        if (settings.isEnabled("perks")) {
            tasks.start(MineClans.PERK_TASK, () -> {
                PerkTask perk = new PerkTask();
                perk.register();
                return perk::cancel;
            });
        } else {
            tasks.stop(MineClans.PERK_TASK);
        }
        // The task itself checks inactive.enabled and inactive.days each day, so it can stay registered.
        tasks.start(MineClans.INACTIVE_TASK, () -> {
            com.arkflame.mineclans.tasks.InactiveMemberTask inactive = new com.arkflame.mineclans.tasks.InactiveMemberTask();
            inactive.register();
            return inactive::cancel;
        });
        if (settings.isEnabled("buffs")) {
            tasks.start(MineClans.BUFF_EXPIRE_TASK, () -> {
                BuffExpireTask buffs = new BuffExpireTask();
                buffs.register();
                return buffs::cancel;
            });
        } else {
            tasks.stop(MineClans.BUFF_EXPIRE_TASK);
        }
        if (settings.isEnabled("power")) {
            tasks.start(MineClans.POWER_TASK, PowerTask::start);
        } else {
            tasks.stop(MineClans.POWER_TASK);
        }
        if (settings.isEnabled("claims")) {
            tasks.start(MineClans.PARTICLE_TASK,
                    () -> ClaimedChunksParticleTask.start(ClaimedChunksParticleTask.CHECK_PERIOD_TICKS));
        } else {
            tasks.stop(MineClans.PARTICLE_TASK);
        }
    }
}
