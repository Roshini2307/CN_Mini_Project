package com.dnsresolver.client;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;

/**
 * Simple command-line client for exercising a running cluster node.
 *
 * Usage:
 *   java com.dnsresolver.client.DNSClientSimulator &lt;host&gt; &lt;port&gt; &lt;domain&gt; [repeatCount]
 *   java com.dnsresolver.client.DNSClientSimulator &lt;host&gt; &lt;port&gt; STATS
 *
 * Sending the same domain with a repeatCount &gt; 1 is a convenient way to
 * watch a query go from an UPSTREAM source on the first call to a CACHE
 * source (with a growing hit count) on subsequent calls.
 */
public class DNSClientSimulator {

    public static void main(String[] args) throws Exception {
        if (args.length < 3) {
            System.out.println("Usage: DNSClientSimulator <host> <port> <domain|STATS> [repeatCount]");
            return;
        }
        String host = args[0];
        int port = Integer.parseInt(args[1]);
        String domain = args[2];
        int repeat = args.length > 3 ? Integer.parseInt(args[3]) : 1;

        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(5000);
            InetAddress addr = InetAddress.getByName(host);
            for (int i = 0; i < repeat; i++) {
                String message = domain.equals("STATS") ? "STATS" : "QUERY|" + domain;
                byte[] data = message.getBytes(StandardCharsets.UTF_8);

                long start = System.nanoTime();
                socket.send(new DatagramPacket(data, data.length, addr, port));

                byte[] buffer = new byte[2048];
                DatagramPacket response = new DatagramPacket(buffer, buffer.length);
                socket.receive(response);
                long elapsedMs = (System.nanoTime() - start) / 1_000_000;

                String reply = new String(response.getData(), 0, response.getLength(), StandardCharsets.UTF_8);
                System.out.printf("[%d] (%d ms) %s%n", i + 1, elapsedMs, reply);
            }
        }
    }
}
