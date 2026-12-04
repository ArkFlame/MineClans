package com.arkflame.mineclans.api;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.Test;

import com.arkflame.mineclans.models.Faction;
import com.arkflame.mineclans.providers.DatabaseExecutor.CheckedRunnable;

/**
 * A chest page whose save failed after every retry must stay in memory and be saved again later, not dropped.
 */
public class ParkedChestPagesTest {

    private static ChestSaveSequencer.Lane inlineLane() {
        return new ChestSaveSequencer.Lane() {
            @Override
            public boolean shuttingDown() {
                return false;
            }

            @Override
            public CompletableFuture<Void> async(CheckedRunnable task) {
                return inline(task);
            }

            @Override
            public CompletableFuture<Void> inline(CheckedRunnable task) {
                try {
                    task.run();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                return CompletableFuture.completedFuture(null);
            }

            @Override
            public void after(long delayMillis, Runnable task) {
                task.run();
            }
        };
    }

    @Test
    public void parkedPageIsKeptUntilItIsSavedSuccessfully() {
        ParkedChestPages parked = new ParkedChestPages();
        UUID clan = UUID.randomUUID();
        parked.park(new Faction(clan), 2, "page-two");
        assertFalse(parked.isEmpty());

        parked.saved(clan, 2, "page-two");
        assertTrue(parked.isEmpty());
    }

    @Test
    public void newerParkReplacesTheHeldCopyForTheSamePage() {
        ParkedChestPages parked = new ParkedChestPages();
        UUID clan = UUID.randomUUID();
        parked.park(new Faction(clan), 0, "old");
        parked.park(new Faction(clan), 0, "new");

        List<ParkedChestPages.Entry> entries = parked.snapshot();
        assertEquals(1, entries.size());
        assertEquals("new", entries.get(0).data);
    }

    @Test
    public void successfulSaveOfOneCopyDoesNotRemoveANewerHeldCopy() {
        ParkedChestPages parked = new ParkedChestPages();
        UUID clan = UUID.randomUUID();
        parked.park(new Faction(clan), 0, "first");
        parked.park(new Faction(clan), 0, "second");

        parked.saved(clan, 0, "first");
        assertEquals("second", parked.snapshot().get(0).data);
    }

    @Test
    public void supersedeDropsTheHeldCopyWhenANewerEditIsBeingSaved() {
        ParkedChestPages parked = new ParkedChestPages();
        UUID clan = UUID.randomUUID();
        parked.park(new Faction(clan), 1, "stale");
        parked.supersede(clan, 1);
        assertTrue(parked.isEmpty());
    }

    @Test
    public void pagesOfDifferentClansAndNumbersAreHeldSeparately() {
        ParkedChestPages parked = new ParkedChestPages();
        UUID a = UUID.randomUUID();
        UUID b = UUID.randomUUID();
        parked.park(new Faction(a), 0, "a0");
        parked.park(new Faction(a), 1, "a1");
        parked.park(new Faction(b), 0, "b0");
        assertEquals(3, parked.snapshot().size());
    }

    @Test
    public void heldEntryKeepsTheFactionSoASuccessfulRetryCanPublishItToOtherServers() {
        ParkedChestPages parked = new ParkedChestPages();
        Faction faction = new Faction(UUID.randomUUID());
        parked.park(faction, 3, "page-three");

        ParkedChestPages.Entry entry = parked.snapshot().get(0);
        assertTrue(entry.faction == faction);
        assertEquals(3, entry.page);
    }

    @Test
    public void failedSaveIsRequeuedThroughTheSequencerAndWrittenOnceTheStoreRecovers() throws Exception {
        ParkedChestPages parked = new ParkedChestPages();
        UUID clan = UUID.randomUUID();
        AtomicBoolean storeDown = new AtomicBoolean(true);
        List<String> written = new ArrayList<>();
        ChestSaveSequencer sequencer = new ChestSaveSequencer(inlineLane(),
                (c, write) -> {
                    if (storeDown.get()) {
                        throw new SQLException("database unavailable");
                    }
                    write.run();
                    return true;
                },
                1, 0L, 0L);

        // First save fails after its attempts: the caller parks the page, as ClanChestOps does on FAILED.
        String data = "chest-data";
        sequencer.submit(clan, () -> written.add(data), (outcome, error) -> {
            if (outcome == ChestSaveSequencer.Outcome.FAILED) {
                parked.park(new Faction(clan), 4, data);
            }
        });
        assertEquals(1, parked.snapshot().size());
        assertTrue(written.isEmpty());

        // Later, with the store back, the held page is submitted again and removed only after it is written.
        storeDown.set(false);
        for (ParkedChestPages.Entry entry : parked.snapshot()) {
            sequencer.submit(entry.clan, () -> written.add(entry.data), (outcome, error) -> {
                if (outcome == ChestSaveSequencer.Outcome.SAVED) {
                    parked.saved(entry.clan, entry.page, entry.data);
                }
            });
        }
        assertEquals(1, written.size());
        assertEquals(data, written.get(0));
        assertTrue(parked.isEmpty());
    }
}
