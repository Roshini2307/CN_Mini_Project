# Distributed DNS Resolver with Intelligent Caching

A pure-Java (no external dependencies) simulation of a distributed DNS
resolver cluster. Each node is a genuinely independent process talking real
UDP, so you can run the nodes on different machines by editing
`config/cluster.properties`.

## Architecture

```
                 client
                   |
              QUERY|domain (UDP)
                   |
                   v
   +---------------------------------------------+
   |               any cluster node               |
   |                                               |
   |  1. consistent-hash the domain -> owner node  |
   |  2. if I'm the owner:                         |
   |        check IntelligentCache                 |
   |        cache hit  -> return immediately        |
   |        cache miss -> resolve via real upstream |
   |                       DNS (UDP/53), cache it    |
   |  3. if a peer owns it:                        |
   |        forward PQUERY|domain to that peer      |
   |        (peer resolves/caches, replies PRESP)   |
   +---------------------------------------------+
```

### Components

| Package | Responsibility |
|---|---|
| `model` | `DNSRecord`, `CacheEntry`, `NodeInfo` — plain data holders |
| `resolver` | `DNSMessageCodec` (RFC 1035 wire format), `UpstreamDNSClient` (real UDP query to 8.8.8.8:53) |
| `cache` | `IntelligentCache` — TTL + hybrid LRU/LFU eviction + refresh-ahead prefetch, `CacheStats` |
| `hashing` | `ConsistentHashRing` — MD5-based ring with 100 virtual nodes per physical node |
| `cluster` | `ClusterNode` (UDP server), `ClusterConfig` (static membership), `PeerClient` (node-to-node forwarding) |
| `client` | `DNSClientSimulator` — CLI test client |

### Why it's "distributed"

Domain ownership is decided by a **consistent-hash ring** built identically
on every node from the same `cluster.properties` file — no leader election
or coordination service needed. Each node only caches and prefetches the
slice of the domain space it owns; queries for domains owned by another node
are transparently forwarded over the internal `PQUERY`/`PRESP` protocol.
Adding or removing a node only reshuffles ownership for roughly `1/N` of the
domain space, thanks to virtual nodes on the ring.

### Why it's "intelligent" caching

`IntelligentCache` does three things a plain `HashMap` cache wouldn't:

1. **Strict TTL honoring** — an entry is never served past its real DNS TTL;
   it's treated as a miss and re-resolved.
2. **Hybrid LRU/LFU eviction** — when full, the evicted entry is chosen by a
   score blending hit frequency (log-dampened), recency, and remaining TTL,
   rather than pure least-recently-used or pure least-frequently-used.
3. **Refresh-ahead prefetching** — a background task re-resolves "hot"
   entries (≥3 hits) once they drop below 20% of their TTL remaining, so
   popular domains rarely pay a cold-miss latency penalty.

## Wire protocols

**Client → node** (plain text over UDP):
```
QUERY|<domain>            -> OK|<domain>|<ip1,ip2>|<ttl>|<source>
STATS                      -> STATS|<nodeId>|size=<n>|hits=.. misses=.. hitRate=..%
```
`<source>` is one of `CACHE(nodeId,hits=N)`, `UPSTREAM(nodeId)`, or
`PEER:nodeId` (query was forwarded).

**Node → node** (internal forwarding):
```
PQUERY|<domain>            -> PRESP|<domain>|<ip1,ip2>|<ttl>
```

**Node → real DNS server** (`UpstreamDNSClient`): standard RFC 1035 binary
query/response over UDP port 53, so this genuinely resolves real domains via
Google Public DNS by default (configurable to any resolver, e.g. `1.1.1.1`).

## Build & run

```bash
chmod +x build.sh run-demo.sh
./build.sh                       # compiles everything into ./out
```

Start a 3-node cluster manually (three separate terminals/processes):

```bash
java -cp out com.dnsresolver.Main node1 config/cluster.properties
java -cp out com.dnsresolver.Main node2 config/cluster.properties
java -cp out com.dnsresolver.Main node3 config/cluster.properties
```

Query it:

```bash
java -cp out com.dnsresolver.client.DNSClientSimulator localhost 9001 example.com 3
java -cp out com.dnsresolver.client.DNSClientSimulator localhost 9001 STATS
```

Or run the whole thing end-to-end with the bundled demo script:

```bash
./run-demo.sh example.com
```

## Notes & limitations

- Requires outbound UDP/53 network access to resolve real domains (some
  sandboxed/corporate networks block this — change the DNS server in
  `UpstreamDNSClient`'s constructor if `8.8.8.8` is unreachable).
- The wire-format codec handles A records only (no AAAA/CNAME/MX, no EDNS0);
  it's scoped to what the cache/demo needs, not a full resolver library.
- Cluster membership is static (a properties file), not dynamically
  discovered — adding a node means updating `cluster.properties` on every
  node and restarting them.
- Everything is single-file-per-class, dependency-free Java (JDK 11+), so it
  compiles with nothing but `javac`.
