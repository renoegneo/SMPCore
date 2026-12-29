package com.maxut.smpcore.buyer;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class LimitTrackerTest {
    @Test
    void firstSaleStartsWindowAndExpiredWindowResetsCounter() {
        LimitTracker tracker = new LimitTracker();
        LimitTracker.Key key = new LimitTracker.Key(UUID.randomUUID(), "miner", "COBBLESTONE");
        long windowMillis = 60_000L;

        assertNotNull(tracker.reserve(key, 6, 10, 1000L, windowMillis));
        LimitTracker.Status active = tracker.status(key, 10, 2000L, windowMillis);
        assertEquals(6, active.sold());
        assertEquals(4, active.remaining());
        assertEquals(61_000L, active.resetAt());

        LimitTracker.Status expired = tracker.status(key, 10, 61_000L, windowMillis);
        assertEquals(0, expired.sold());
        assertEquals(10, expired.remaining());
    }

    @Test
    void reservationCanBeRolledBack() {
        LimitTracker tracker = new LimitTracker();
        LimitTracker.Key key = new LimitTracker.Key(UUID.randomUUID(), "farmer", "WHEAT");
        LimitTracker.Reservation reservation = tracker.reserve(key, 5, 10, 0L, 10_000L);
        tracker.rollback(reservation);
        assertEquals(10, tracker.status(key, 10, 1L, 10_000L).remaining());
    }

    @Test
    void cannotReservePastLimit() {
        LimitTracker tracker = new LimitTracker();
        LimitTracker.Key key = new LimitTracker.Key(UUID.randomUUID(), "miner", "GOLD_INGOT");
        assertNotNull(tracker.reserve(key, 8, 10, 0L, 60_000L));
        assertNull(tracker.reserve(key, 3, 10, 1000L, 60_000L));
    }

    @Test
    void rollingBackOneReservationPreservesLaterReservations() {
        LimitTracker tracker = new LimitTracker();
        LimitTracker.Key key = new LimitTracker.Key(UUID.randomUUID(), "miner", "COBBLESTONE");
        LimitTracker.Reservation first = tracker.reserve(key, 5, 20, 0L, 60_000L);
        LimitTracker.Reservation second = tracker.reserve(key, 3, 20, 1000L, 60_000L);

        tracker.rollback(first);
        assertEquals(17, tracker.status(key, 20, 2000L, 60_000L).remaining());
        tracker.rollback(second);
        assertEquals(20, tracker.status(key, 20, 3000L, 60_000L).remaining());
    }
}
