package com.arkflame.mineclans.services;

import java.util.UUID;
import java.util.concurrent.Callable;

/**
 * Runs a clan-keyed write under the disband guard and says whether it was admitted.
 *
 * <p>A write for a clan that is being disbanded is not executed and is reported as not admitted, so the caller
 * can tell the player the change was not saved instead of reporting success. An admitted write is counted as
 * in flight in {@link DisbandTombstones} while it runs, so the disband waits for it before deleting the clan.
 */
public final class ClanWrites {

    private ClanWrites() {
    }

    /** Result of a guarded write: {@code admitted} is false when the write was skipped and {@code value} is null. */
    public static final class Outcome<T> {
        public final boolean admitted;
        public final T value;

        private Outcome(boolean admitted, T value) {
            this.admitted = admitted;
            this.value = value;
        }
    }

    /** Runs {@code work} for {@code clanId} unless the clan is being disbanded. Work exceptions propagate. */
    public static <T> Outcome<T> run(DisbandTombstones tombstones, UUID clanId, Callable<T> work) throws Exception {
        DisbandTombstones.WriteTicket ticket = tombstones.begin(clanId);
        if (ticket == null) {
            return new Outcome<>(false, null);
        }
        try {
            return new Outcome<>(true, work.call());
        } finally {
            ticket.close();
        }
    }
}
