package com.dnsresolver.cluster;

import com.dnsresolver.model.DNSRecord;
import com.dnsresolver.model.NodeInfo;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

/**
 * Speaks the internal peer-to-peer forwarding protocol: a node that does not
 * own a domain (per the shared consistent-hash ring) forwards the query to
 * whichever node does, rather than resolving and caching it locally. This
 * keeps caching/prefetching responsibility for a given domain consolidated
 * on one node cluster-wide, instead of every node duplicating the same
 * upstream lookups and cache entries.
 *
 * Wire format (UDP, plain text, pipe-delimited):
 *   request:  "PQUERY|<domain>"
 *   response: "PRESP|<domain>|<ip1,ip2,...>|<ttlSeconds>"
 */
public class PeerClient {

    private final int timeoutMillis;

    public PeerClient(int timeoutMillis) {
        this.timeoutMillis = timeoutMillis;
    }

    public DNSRecord forward(NodeInfo owner, String domain) throws Exception {
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(timeoutMillis);
            String message = "PQUERY|" + domain;
            byte[] data = message.getBytes(StandardCharsets.UTF_8);
            InetAddress address = InetAddress.getByName(owner.getHost());
            socket.send(new DatagramPacket(data, data.length, address, owner.getPort()));

            byte[] buffer = new byte[2048];
            DatagramPacket response = new DatagramPacket(buffer, buffer.length);
            socket.receive(response);
            String reply = new String(response.getData(), 0, response.getLength(), StandardCharsets.UTF_8);
            return parse(reply);
        }
    }

    private DNSRecord parse(String reply) {
        String[] parts = reply.split("\\|");
        if (parts.length < 4 || !parts[0].equals("PRESP")) {
            throw new IllegalStateException("Malformed peer response: " + reply);
        }
        String domain = parts[1];
        List<String> ips = Arrays.asList(parts[2].split(","));
        long ttl = Long.parseLong(parts[3]);
        return new DNSRecord(domain, ips, ttl);
    }
}
