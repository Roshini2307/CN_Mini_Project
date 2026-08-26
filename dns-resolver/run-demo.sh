#!/bin/bash
# Launches a 3-node cluster in the background, runs a few demo queries
# against it (showing UPSTREAM -> CACHE transitions and cross-node
# forwarding), then leaves the cluster running until you press Enter.
set -e
cd "$(dirname "$0")"

if [ ! -d out ]; then
  ./build.sh
fi

echo "Starting node1, node2, node3..."
java -cp out com.dnsresolver.Main node1 config/cluster.properties > node1.log 2>&1 &
PID1=$!
java -cp out com.dnsresolver.Main node2 config/cluster.properties > node2.log 2>&1 &
PID2=$!
java -cp out com.dnsresolver.Main node3 config/cluster.properties > node3.log 2>&1 &
PID3=$!

cleanup() {
  echo "Stopping nodes..."
  kill $PID1 $PID2 $PID3 2>/dev/null || true
}
trap cleanup EXIT

sleep 1

DOMAIN=${1:-example.com}
echo ""
echo "Querying '$DOMAIN' through node1 three times (watch source change UPSTREAM -> CACHE):"
java -cp out com.dnsresolver.client.DNSClientSimulator localhost 9001 "$DOMAIN" 3

echo ""
echo "Querying the same domain through node2 (may forward internally to whichever node owns it):"
java -cp out com.dnsresolver.client.DNSClientSimulator localhost 9002 "$DOMAIN" 1

echo ""
echo "Cache stats per node:"
java -cp out com.dnsresolver.client.DNSClientSimulator localhost 9001 STATS
java -cp out com.dnsresolver.client.DNSClientSimulator localhost 9002 STATS
java -cp out com.dnsresolver.client.DNSClientSimulator localhost 9003 STATS

echo ""
echo "Cluster is running (logs: node1.log, node2.log, node3.log). Press Enter to stop it."
read -r
