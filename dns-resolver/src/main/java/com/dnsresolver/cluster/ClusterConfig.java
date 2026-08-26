package com.dnsresolver.cluster;

import com.dnsresolver.model.NodeInfo;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/**
 * Loads the static cluster membership list from a properties file of the
 * form {@code nodeId=host:port}, one line per node. Every node in the
 * cluster loads the same file, so every node builds an identical consistent
 * hash ring and therefore agrees on domain ownership without needing a
 * separate coordination service.
 */
public class ClusterConfig {

    private final Map<String, NodeInfo> nodes = new LinkedHashMap<>();

    public static ClusterConfig load(String path) throws IOException {
        ClusterConfig config = new ClusterConfig();
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(Paths.get(path))) {
            props.load(in);
        }
        for (String nodeId : props.stringPropertyNames()) {
            String[] hostPort = props.getProperty(nodeId).split(":");
            config.nodes.put(nodeId, new NodeInfo(nodeId, hostPort[0], Integer.parseInt(hostPort[1])));
        }
        return config;
    }

    public Map<String, NodeInfo> getNodes() {
        return nodes;
    }

    public NodeInfo get(String nodeId) {
        return nodes.get(nodeId);
    }
}
