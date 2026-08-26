package com.dnsresolver.cache;

import com.dnsresolver.model.CacheEntry;
import com.dnsresolver.model.DNSRecord;
import com.dnsresolver.resolver.RecordResolver;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * A self-managing DNS cache combining three "intelligent" behaviours:
 *
 * <ol>
 *   <li><b>Strict TTL honoring</b> - an entry is never served once its
 *       authoritative TTL has elapsed; it is treated as a miss and
 *       re-resolved.</li>
 *   <li><b>Hybrid recency/frequency eviction</b> - when the cache is at
 *       capacity, the entry evicted is chosen by a score that blends how
 *       often it's been hit, how recently it was hit, and how much TTL it
 *       has left, approximating an LFU+LRU hybrid rather than either alone.</li>
 *   <li><b>Refresh-ahead prefetching</b> - entries that are both "hot"
 *       (accessed at least {@link #HOT_HIT_THRESHOLD} times) and close to
 *       expiring are proactively re-resolved in the background, so popular
 *       domains rarely pay the upstream-resolution latency penalty a cold
 *       miss would otherwise incur.</li>
 * </ol>
 */
public class IntelligentCache {

    private static final Logger LOG = Logger.getLogger(IntelligentCache.class.getName());

    /** An entry becomes a prefetch candidate once less than this fraction of its TTL remains. */
    private static final double PREFETCH_THRESHOLD_RATIO = 0.2;
    /** Minimum hit count before a record is considered "hot" enough to refresh ahead of expiry. */
    private static final int HOT_HIT_THRESHOLD = 3;

    private final int capacity;
    private final RecordResolver resolver;
    private final Map<String, CacheEntry> store = new ConcurrentHashMap<>();
    private final CacheStats stats = new CacheStats();
    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(2);

    public IntelligentCache(int capacity, RecordResolver resolver) {
        this.capacity = capacity;
        this.resolver = resolver;
        startBackgroundMaintenance();
    }

    /** Returns the live entry for a domain, or {@code null} on a miss/expiry (never returns a stale entry). */
    public CacheEntry get(String domain) {
        CacheEntry entry = store.get(domain);
        if (entry == null) {
            stats.miss();
            return null;
        }
        if (entry.isExpired()) {
            store.remove(domain, entry);
            stats.miss();
            return null;
        }
        entry.recordAccess();
        stats.hit();
        return entry;
    }

    public void put(String domain, DNSRecord record) {
        evictIfNeededFor(domain);
        store.put(domain, new CacheEntry(record));
    }

    public CacheStats getStats() {
        return stats;
    }

    public int size() {
        return store.size();
    }

    private void evictIfNeededFor(String incomingDomain) {
        if (store.size() < capacity || store.containsKey(incomingDomain)) {
            return;
        }
        String victim = null;
        double worst = Double.MAX_VALUE;
        long now = System.currentTimeMillis();
        for (Map.Entry<String, CacheEntry> e : store.entrySet()) {
            double s = score(e.getValue(), now);
            if (s < worst) {
                worst = s;
                victim = e.getKey();
            }
        }
        if (victim != null) {
            store.remove(victim);
            stats.eviction();
        }
    }

    /**
     * Higher score = more valuable to keep. Combines access frequency
     * (log-dampened so one-off bursts don't dominate forever), recency, and
     * remaining TTL, so a domain queried once long ago is evicted before one
     * queried repeatedly and recently, even if the latter has less TTL left.
     */
    private double score(CacheEntry entry, long now) {
        double ageSeconds = Math.max(1, (now - entry.getLastAccessedMillis()) / 1000.0);
        double recencyWeight = 1.0 / ageSeconds;
        double frequencyWeight = Math.log(1 + entry.getHitCount());
        double ttlWeight = entry.remainingTtlRatio();
        return (frequencyWeight * 2.0 + recencyWeight) * (0.5 + 0.5 * ttlWeight);
    }

    private void startBackgroundMaintenance() {
        // Sweep hard-expired entries that were never re-accessed (and so never lazily evicted by get()).
        scheduler.scheduleAtFixedRate(() ->
                store.entrySet().removeIf(e -> e.getValue().isExpired()), 5, 5, TimeUnit.SECONDS);

        // Refresh-ahead: proactively re-resolve hot entries shortly before they expire.
        scheduler.scheduleAtFixedRate(() -> {
            for (Map.Entry<String, CacheEntry> e : store.entrySet()) {
                CacheEntry entry = e.getValue();
                if (entry.getHitCount() >= HOT_HIT_THRESHOLD
                        && !entry.isExpired()
                        && entry.remainingTtlRatio() <= PREFETCH_THRESHOLD_RATIO) {
                    String domain = e.getKey();
                    scheduler.submit(() -> refresh(domain));
                }
            }
        }, 5, 5, TimeUnit.SECONDS);
    }

    private void refresh(String domain) {
        try {
            DNSRecord fresh = resolver.resolve(domain);
            store.put(domain, new CacheEntry(fresh));
            stats.prefetch();
            LOG.fine("Refreshed hot entry ahead of expiry: " + domain);
        } catch (Exception ex) {
            LOG.warning("Prefetch refresh failed for " + domain + ": " + ex.getMessage());
        }
    }

    public void shutdown() {
        scheduler.shutdownNow();
    }
}
