package com.dnsresolver;

import com.dnsresolver.cluster.ClusterConfig;
import com.dnsresolver.cluster.ClusterNode;
import com.dnsresolver.model.NodeInfo;

/**
 * Entry point for launching one node of the distributed resolver cluster.
 *
 * Usage: java com.dnsresolver.Main &lt;nodeId&gt; &lt;clusterConfigPath&gt; [cacheCapacity]
 *
 * Example, running a 3-node cluster on one machine (3 separate JVMs, each
 * one a genuinely independent process communicating over real UDP sockets):
 *
 *   java com.dnsresolver.Main node1 config/cluster.properties
 *   java com.dnsresolver.Main node2 config/cluster.properties
 *   java com.dnsresolver.Main node3 config/cluster.properties
 */
public class Main {

    public static void main(String[] args) throws Exception {
        if (args.length < 2) {
            System.out.println("Usage: Main <nodeId> <clusterConfigPath> [cacheCapacity]");
            System.exit(1);
        }
        String nodeId = args[0];
        String configPath = args[1];
        int cacheCapacity = args.length > 2 ? Integer.parseInt(args[2]) : 500;

        ClusterConfig config = ClusterConfig.load(configPath);
        NodeInfo self = config.get(nodeId);
        if (self == null) {
            throw new IllegalArgumentException("Unknown node id '" + nodeId + "' - not found in " + configPath);
        }

        ClusterNode node = new ClusterNode(self, config, cacheCapacity);
        Runtime.getRuntime().addShutdownHook(new Thread(node::stop));
        node.start();
    }
}
