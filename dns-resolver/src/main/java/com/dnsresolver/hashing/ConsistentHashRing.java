package com.dnsresolver.hashing;

import com.dnsresolver.model.NodeInfo;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collection;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * Standard consistent-hash ring with virtual nodes, used to deterministically
 * assign "ownership" of a domain to exactly one physical node in the
 * cluster. This is what makes the cache distributed rather than merely
 * replicated: each node only caches (and refresh-ahead-prefetches) the slice
 * of the domain space it owns, and peers forward requests for domains they
 * don't own to whichever node does.
 *
 * Virtual nodes (multiple ring positions per physical node) keep the domain
 * space spread evenly even with a small number of physical nodes, and mean
 * that adding/removing a node only reshuffles ownership for roughly 1/N of
 * the key space instead of everything.
 */
public class ConsistentHashRing {

    private final SortedMap<Long, NodeInfo> ring = new TreeMap<>();
    private final int virtualNodesPerNode;

    public ConsistentHashRing(int virtualNodesPerNode) {
        this.virtualNodesPerNode = virtualNodesPerNode;
    }

    public synchronized void addNode(NodeInfo node) {
        for (int i = 0; i < virtualNodesPerNode; i++) {
            ring.put(hash(node.getNodeId() + "#" + i), node);
        }
    }

    public synchronized void addNodes(Collection<NodeInfo> nodes) {
        for (NodeInfo n : nodes) {
            addNode(n);
        }
    }

    /** Returns the node responsible for the given key (e.g. a domain name). */
    public synchronized NodeInfo owner(String key) {
        if (ring.isEmpty()) {
            return null;
        }
        long h = hash(key);
        SortedMap<Long, NodeInfo> tail = ring.tailMap(h);
        Long targetKey = tail.isEmpty() ? ring.firstKey() : tail.firstKey();
        return ring.get(targetKey);
    }

    private long hash(String key) {
        try {
            MessageDigest md5 = MessageDigest.getInstance("MD5");
            byte[] digest = md5.digest(key.getBytes(StandardCharsets.UTF_8));
            long h = 0;
            for (int i = 0; i < 8; i++) {
                h = (h << 8) | (digest[i] & 0xFF);
            }
            return h;
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
