package com.dnsresolver.model;

import java.util.Objects;

/** Identity and network address of one node in the resolver cluster. */
public class NodeInfo {

    private final String nodeId;
    private final String host;
    private final int port;

    public NodeInfo(String nodeId, String host, int port) {
        this.nodeId = nodeId;
        this.host = host;
        this.port = port;
    }

    public String getNodeId() {
        return nodeId;
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof NodeInfo)) return false;
        NodeInfo other = (NodeInfo) o;
        return port == other.port && nodeId.equals(other.nodeId) && host.equals(other.host);
    }

    @Override
    public int hashCode() {
        return Objects.hash(nodeId, host, port);
    }

    @Override
    public String toString() {
        return nodeId + "(" + host + ":" + port + ")";
    }
}
