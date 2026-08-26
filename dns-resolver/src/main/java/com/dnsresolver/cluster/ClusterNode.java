package com.dnsresolver.cluster;

import com.dnsresolver.cache.IntelligentCache;
import com.dnsresolver.hashing.ConsistentHashRing;
import com.dnsresolver.model.CacheEntry;
import com.dnsresolver.model.DNSRecord;
import com.dnsresolver.model.NodeInfo;
import com.dnsresolver.resolver.UpstreamDNSClient;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

/**
 * A single node in the distributed resolver cluster. Listens on UDP for
 * three kinds of messages:
 *
 * <pre>
 *   QUERY|&lt;domain&gt;   - from an external client
 *   PQUERY|&lt;domain&gt;  - from a peer node forwarding a request it doesn't own
 *   STATS             - from an external client, returns this node's cache stats
 * </pre>
 *
 * Each node runs its own {@link IntelligentCache}. Ownership of a domain
 * (i.e. which node is responsible for caching and prefetching it) is
 * determined by a consistent-hash ring built identically on every node from
 * the shared static cluster configuration - so no separate coordination
 * service or leader election is needed for nodes to agree on routing.
 */
public class ClusterNode {

    private static final Logger LOG = Logger.getLogger(ClusterNode.class.getName());

    private final NodeInfo self;
    private final ConsistentHashRing ring;
    private final IntelligentCache cache;
    private final UpstreamDNSClient upstream;
    private final PeerClient peerClient = new PeerClient(2000);
    private final ExecutorService workers = Executors.newFixedThreadPool(8);
    private volatile boolean running = true;

    public ClusterNode(NodeInfo self, ClusterConfig config, int cacheCapacity) throws Exception {
        this.self = self;
        this.ring = new ConsistentHashRing(100);
        this.ring.addNodes(config.getNodes().values());
        this.upstream = new UpstreamDNSClient();
        this.cache = new IntelligentCache(cacheCapacity, upstream);
    }

    public void start() throws Exception {
        try (DatagramSocket socket = new DatagramSocket(self.getPort())) {
            LOG.info("Node " + self.getNodeId() + " listening on " + self.getHost() + ":" + self.getPort());
            byte[] buffer = new byte[1024];
            while (running) {
                DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                socket.receive(packet);
                byte[] data = packet.getData().clone();
                int length = packet.getLength();
                InetAddress replyAddr = packet.getAddress();
                int replyPort = packet.getPort();
                workers.submit(() -> handle(socket, data, length, replyAddr, replyPort));
            }
        }
    }

    private void handle(DatagramSocket socket, byte[] data, int length, InetAddress addr, int port) {
        String message = new String(data, 0, length, StandardCharsets.UTF_8);
        try {
            if (message.startsWith("QUERY|")) {
                handleClientQuery(socket, message.substring("QUERY|".length()).trim(), addr, port);
            } else if (message.startsWith("PQUERY|")) {
                handlePeerQuery(socket, message.substring("PQUERY|".length()).trim(), addr, port);
            } else if (message.trim().equals("STATS")) {
                String reply = "STATS|" + self.getNodeId() + "|size=" + cache.size() + "|" + cache.getStats();
                send(socket, reply, addr, port);
            }
        } catch (Exception e) {
            send(socket, "ERR|" + e.getMessage(), addr, port);
        }
    }

    private void handleClientQuery(DatagramSocket socket, String domain, InetAddress addr, int port) throws Exception {
        NodeInfo owner = ring.owner(domain);
        DNSRecord record;
        String source;
        if (owner.getNodeId().equals(self.getNodeId())) {
            CacheResult result = resolveLocally(domain);
            record = result.record;
            source = result.source;
        } else {
            record = peerClient.forward(owner, domain);
            source = "PEER:" + owner.getNodeId();
        }
        String reply = "OK|" + domain + "|" + String.join(",", record.getIpAddresses())
                + "|" + record.getTtlSeconds() + "|" + source;
        send(socket, reply, addr, port);
    }

    private void handlePeerQuery(DatagramSocket socket, String domain, InetAddress addr, int port) throws Exception {
        CacheResult result = resolveLocally(domain);
        String reply = "PRESP|" + domain + "|" + String.join(",", result.record.getIpAddresses())
                + "|" + result.record.getTtlSeconds();
        send(socket, reply, addr, port);
    }

    private static class CacheResult {
        final DNSRecord record;
        final String source;

        CacheResult(DNSRecord record, String source) {
            this.record = record;
            this.source = source;
        }
    }

    private CacheResult resolveLocally(String domain) throws Exception {
        CacheEntry cached = cache.get(domain);
        if (cached != null) {
            return new CacheResult(cached.getRecord(),
                    "CACHE(" + self.getNodeId() + ",hits=" + cached.getHitCount() + ")");
        }
        DNSRecord fresh = upstream.resolve(domain);
        cache.put(domain, fresh);
        return new CacheResult(fresh, "UPSTREAM(" + self.getNodeId() + ")");
    }

    private void send(DatagramSocket socket, String message, InetAddress addr, int port) {
        try {
            byte[] data = message.getBytes(StandardCharsets.UTF_8);
            socket.send(new DatagramPacket(data, data.length, addr, port));
        } catch (Exception e) {
            LOG.warning("Failed to send reply: " + e.getMessage());
        }
    }

    public void stop() {
        running = false;
        cache.shutdown();
        workers.shutdown();
    }
}
