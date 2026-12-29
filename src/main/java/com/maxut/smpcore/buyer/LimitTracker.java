package com.maxut.smpcore.buyer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class LimitTracker {
    public record Key(UUID playerId, String profile, String material) {}

    public record Entry(long windowStartedAt, int sold) {}

    public record Status(int sold, int remaining, long resetAt) {
        public long millisUntilReset(long now) {
            return resetAt <= now ? 0L : resetAt - now;
        }
    }

    public record Reservation(Key key, Entry previous, Entry applied, int amount) {}

    private final Map<Key, Entry> entries = new HashMap<>();

    public synchronized Status status(Key key, int limit, long now, long windowMillis) {
        Entry entry = currentEntry(key, now, windowMillis);
        if (entry == null) return new Status(0, Math.max(0, limit), 0L);
        long resetAt = saturatedAdd(entry.windowStartedAt(), windowMillis);
        return new Status(entry.sold(), Math.max(0, limit - entry.sold()), resetAt);
    }

    public synchronized Reservation reserve(Key key, int amount, int limit, long now, long windowMillis) {
        if (amount <= 0 || limit < 0 || windowMillis <= 0) return null;
        Entry previous = entries.get(key);
        Entry current = isExpired(previous, now, windowMillis) ? null : previous;
        int used = current == null ? 0 : current.sold();
        if (amount > limit - used) return null;
        Entry applied = new Entry(current == null ? now : current.windowStartedAt(), used + amount);
        entries.put(key, applied);
        return new Reservation(key, previous, applied, amount);
    }

    public synchronized void rollback(Reservation reservation) {
        if (reservation == null) return;
        Entry current = entries.get(reservation.key());
        if (current == null || current.windowStartedAt() != reservation.applied().windowStartedAt()
                || current.sold() < reservation.amount()) {
            return;
        }
        int remaining = current.sold() - reservation.amount();
        Entry previous = reservation.previous();
        if (remaining == 0 && (previous == null || previous.windowStartedAt() != current.windowStartedAt())) {
            entries.remove(reservation.key());
        } else {
            entries.put(reservation.key(), new Entry(current.windowStartedAt(), remaining));
        }
    }

    public synchronized Map<Key, Entry> snapshot() {
        return Map.copyOf(entries);
    }

    public synchronized void restore(Map<Key, Entry> restoredEntries) {
        entries.clear();
        if (restoredEntries != null) entries.putAll(restoredEntries);
    }

    private Entry currentEntry(Key key, long now, long windowMillis) {
        Entry entry = entries.get(key);
        return isExpired(entry, now, windowMillis) ? null : entry;
    }

    private static boolean isExpired(Entry entry, long now, long windowMillis) {
        return entry != null && windowMillis > 0 && now >= entry.windowStartedAt()
                && now - entry.windowStartedAt() >= windowMillis;
    }

    private static long saturatedAdd(long left, long right) {
        if (right > 0 && left > Long.MAX_VALUE - right) return Long.MAX_VALUE;
        return left + right;
    }
}
