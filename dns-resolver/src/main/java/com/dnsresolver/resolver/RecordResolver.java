package com.dnsresolver.resolver;

import com.dnsresolver.model.DNSRecord;

/**
 * Anything capable of turning a domain name into a fresh {@link DNSRecord}.
 * Abstracted out so the cache's refresh-ahead logic doesn't need to know
 * whether resolution happens via a real upstream DNS server, a mock, or a
 * different strategy entirely.
 */
@FunctionalInterface
public interface RecordResolver {
    DNSRecord resolve(String domain) throws Exception;
}
