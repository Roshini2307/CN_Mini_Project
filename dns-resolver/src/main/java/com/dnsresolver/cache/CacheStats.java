package com.dnsresolver.cache;

import java.util.concurrent.atomic.AtomicLong;

/** Thread-safe counters exposed by {@link IntelligentCache} for monitoring. */
public class CacheStats {

    private final AtomicLong hits = new AtomicLong();
    private final AtomicLong misses = new AtomicLong();
    private final AtomicLong evictions = new AtomicLong();
    private final AtomicLong prefetches = new AtomicLong();

    void hit() {
        hits.incrementAndGet();
    }

    void miss() {
        misses.incrementAndGet();
    }

    void eviction() {
        evictions.incrementAndGet();
    }

    void prefetch() {
        prefetches.incrementAndGet();
    }

    public long getHits() {
        return hits.get();
    }

    public long getMisses() {
        return misses.get();
    }

    public long getEvictions() {
        return evictions.get();
    }

    public long getPrefetches() {
        return prefetches.get();
    }

    public double hitRate() {
        long total = hits.get() + misses.get();
        return total == 0 ? 0.0 : (double) hits.get() / total;
    }

    @Override
    public String toString() {
        return String.format("hits=%d misses=%d hitRate=%.1f%% evictions=%d prefetches=%d",
                hits.get(), misses.get(), hitRate() * 100, evictions.get(), prefetches.get());
    }
}
