package com.arkflame.mineclans.effects;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The one-time latch behind the border renderer's failure logging. A fake renderer fails on every tick, the way a
 * server that refuses coloured dust does, and the test proves the console sees one line per distinct failure.
 */
public class BukkitBorderRendererLatchTest {
    private final Logger logger = Logger.getLogger("BukkitBorderRendererLatchTest");
    private final List<LogRecord> records = new ArrayList<>();
    private final Handler capture = new Handler() {
        @Override
        public void publish(LogRecord record) {
            records.add(record);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };

    @Before
    public void captureLog() {
        logger.setUseParentHandlers(false);
        logger.setLevel(Level.ALL);
        capture.setLevel(Level.ALL);
        logger.addHandler(capture);
    }

    @After
    public void releaseLog() {
        logger.removeHandler(capture);
    }

    /** A renderer whose coloured-dust call always fails the way the reflective spawn does. */
    private static Throwable failingDustSpawn(int tick) {
        return new InvocationTargetException(new IllegalArgumentException("dust refused on tick " + tick));
    }

    @Test
    public void aFailureOnEveryTickIsLoggedExactlyOnce() {
        BukkitBorderRenderer.FailureLatch latch = new BukkitBorderRenderer.FailureLatch(logger);

        int firsts = 0;
        for (int tick = 0; tick < 500; tick++) {
            Throwable failure = failingDustSpawn(tick);
            if (latch.report(Level.WARNING, BukkitBorderRenderer.key(failure),
                    "Coloured border particles failed; falling back to plain particles", failure)) {
                firsts++;
            }
        }

        assertEquals("the first failure is the only one logged", 1, firsts);
        assertEquals("one record for 500 failing ticks", 1, records.size());
        assertEquals(Level.WARNING, records.get(0).getLevel());
        assertEquals(1, latch.distinctFailures());
    }

    @Test
    public void aDifferentFailureIsLoggedOnceMoreAndNoRepeatOfEither() {
        BukkitBorderRenderer.FailureLatch latch = new BukkitBorderRenderer.FailureLatch(logger);
        Throwable refused = failingDustSpawn(0);
        Throwable missing = new NoSuchMethodError("spawnParticle");

        latch.report(Level.WARNING, BukkitBorderRenderer.key(refused), "refused", refused);
        latch.report(Level.WARNING, BukkitBorderRenderer.key(missing), "missing", missing);
        for (int i = 0; i < 100; i++) {
            latch.report(Level.WARNING, BukkitBorderRenderer.key(refused), "refused", refused);
            latch.report(Level.WARNING, BukkitBorderRenderer.key(missing), "missing", missing);
        }

        assertEquals(2, records.size());
        assertEquals(2, latch.distinctFailures());
    }

    @Test
    public void reportSaysWhetherItLoggedSoACallerCanTellFirstFromRepeat() {
        BukkitBorderRenderer.FailureLatch latch = new BukkitBorderRenderer.FailureLatch(logger);
        Throwable failure = failingDustSpawn(1);

        assertTrue(latch.report(Level.FINE, "dust-init:x", "not on this server", failure));
        assertFalse(latch.report(Level.FINE, "dust-init:x", "not on this server", failure));
    }

    @Test
    public void keyUnwrapsTheReflectionWrapperAndIgnoresPerTickMessages() {
        assertEquals("java.lang.IllegalArgumentException",
                BukkitBorderRenderer.key(failingDustSpawn(3)));
        assertEquals("java.lang.ClassNotFoundException",
                BukkitBorderRenderer.key(new ClassNotFoundException("org.bukkit.Particle")));
    }
}
