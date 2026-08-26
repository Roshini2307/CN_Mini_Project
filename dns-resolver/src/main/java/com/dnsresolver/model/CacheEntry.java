package com.dnsresolver.model;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Wraps a {@link DNSRecord} with the bookkeeping the intelligent cache needs:
 * how many times it has been hit, when it was last accessed, and when it
 * actually expires (which can be pushed forward by refresh-ahead prefetching
 * without waiting for a client to trigger a re-resolve).
 */
public class CacheEntry {

    private final DNSRecord record;
    private final long insertedAtMillis;
    private final long originalTtlMillis;
    private volatile long expiresAtMillis;
    private final AtomicInteger hitCount = new AtomicInteger(0);
    private final AtomicLong lastAccessedMillis;

    public CacheEntry(DNSRecord record) {
        this.record = record;
        this.insertedAtMillis = System.currentTimeMillis();
        this.originalTtlMillis = Math.max(1000L, record.getTtlSeconds() * 1000L);
        this.expiresAtMillis = insertedAtMillis + originalTtlMillis;
        this.lastAccessedMillis = new AtomicLong(insertedAtMillis);
    }

    public void recordAccess() {
        hitCount.incrementAndGet();
        lastAccessedMillis.set(System.currentTimeMillis());
    }

    public boolean isExpired() {
        return System.currentTimeMillis() > expiresAtMillis;
    }

    /** Fraction of the original TTL window still remaining, clamped to [0, 1]. */
    public double remainingTtlRatio() {
        long now = System.currentTimeMillis();
        double remaining = (expiresAtMillis - now) / (double) originalTtlMillis;
        return Math.max(0.0, Math.min(1.0, remaining));
    }

    public DNSRecord getRecord() {
        return record;
    }

    public int getHitCount() {
        return hitCount.get();
    }

    public long getLastAccessedMillis() {
        return lastAccessedMillis.get();
    }

    public long getInsertedAtMillis() {
        return insertedAtMillis;
    }

    public long getExpiresAtMillis() {
        return expiresAtMillis;
    }
}
