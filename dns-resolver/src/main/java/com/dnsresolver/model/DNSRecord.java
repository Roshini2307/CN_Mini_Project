package com.dnsresolver.model;

import java.io.Serializable;
import java.util.Collections;
import java.util.List;

/**
 * An immutable resolved DNS answer: a domain name, the set of IPv4 addresses
 * it resolved to, and the TTL (in seconds) that the authoritative/upstream
 * resolver attached to the answer.
 */
public class DNSRecord implements Serializable {

    private final String domain;
    private final List<String> ipAddresses;
    private final long ttlSeconds;
    private final long resolvedAtEpochMillis;

    public DNSRecord(String domain, List<String> ipAddresses, long ttlSeconds) {
        this.domain = domain;
        this.ipAddresses = Collections.unmodifiableList(ipAddresses);
        this.ttlSeconds = ttlSeconds;
        this.resolvedAtEpochMillis = System.currentTimeMillis();
    }

    public String getDomain() {
        return domain;
    }

    public List<String> getIpAddresses() {
        return ipAddresses;
    }

    public long getTtlSeconds() {
        return ttlSeconds;
    }

    public long getResolvedAtEpochMillis() {
        return resolvedAtEpochMillis;
    }

    @Override
    public String toString() {
        return domain + " -> " + String.join(",", ipAddresses) + " (ttl=" + ttlSeconds + "s)";
    }
}
