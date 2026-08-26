package com.dnsresolver.resolver;

import com.dnsresolver.model.DNSRecord;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Resolves domains by speaking real DNS wire protocol (UDP, port 53) to an
 * upstream resolver such as Google Public DNS (8.8.8.8) or Cloudflare
 * (1.1.1.1). This is what a cache miss ultimately falls back to.
 */
public class UpstreamDNSClient implements RecordResolver {

    private final InetAddress dnsServer;
    private final int dnsPort;
    private final int timeoutMillis;

    public UpstreamDNSClient(String dnsServerIp, int dnsPort, int timeoutMillis) throws UnknownHostException {
        this.dnsServer = InetAddress.getByName(dnsServerIp);
        this.dnsPort = dnsPort;
        this.timeoutMillis = timeoutMillis;
    }

    /** Defaults to Google Public DNS with a 3 second timeout. */
    public UpstreamDNSClient() throws UnknownHostException {
        this("8.8.8.8", 53, 3000);
    }

    @Override
    public DNSRecord resolve(String domain) throws Exception {
        int transactionId = ThreadLocalRandom.current().nextInt(0xFFFF);
        byte[] query = DNSMessageCodec.buildQuery(domain, transactionId);

        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(timeoutMillis);
            socket.send(new DatagramPacket(query, query.length, dnsServer, dnsPort));

            byte[] buffer = new byte[512];
            DatagramPacket response = new DatagramPacket(buffer, buffer.length);
            socket.receive(response);

            DNSMessageCodec.ParsedAnswer parsed =
                    DNSMessageCodec.parseResponse(response.getData(), response.getLength());
            if (parsed.ipAddresses.isEmpty()) {
                throw new UnknownHostException("No A record found for " + domain);
            }
            return new DNSRecord(domain, parsed.ipAddresses, Math.max(parsed.ttlSeconds, 1));
        }
    }
}
