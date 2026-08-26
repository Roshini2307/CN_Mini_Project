package com.dnsresolver.resolver;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Minimal encoder/decoder for the DNS wire format (RFC 1035), just enough to
 * issue a standard A-record query against a real upstream resolver (e.g.
 * 8.8.8.8:53) and parse the answer section - including the authoritative
 * TTL - without pulling in any external library.
 *
 * This intentionally does not handle every record type, EDNS0, or full name
 * compression on the question side; it is scoped to what the resolver needs.
 */
public final class DNSMessageCodec {

    private static final int TYPE_A = 1;
    private static final int CLASS_IN = 1;

    private DNSMessageCodec() {
    }

    /** Builds a standard, recursion-desired A-record query packet. */
    public static byte[] buildQuery(String domain, int transactionId) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        writeShort(out, transactionId);
        writeShort(out, 0x0100); // flags: standard query, recursion desired
        writeShort(out, 1);      // QDCOUNT
        writeShort(out, 0);      // ANCOUNT
        writeShort(out, 0);      // NSCOUNT
        writeShort(out, 0);      // ARCOUNT

        for (String label : domain.split("\\.")) {
            byte[] bytes = label.getBytes(StandardCharsets.US_ASCII);
            out.write(bytes.length);
            out.write(bytes, 0, bytes.length);
        }
        out.write(0); // root label
        writeShort(out, TYPE_A);
        writeShort(out, CLASS_IN);
        return out.toByteArray();
    }

    /** Result of parsing an answer section: the A-record IPs and their TTL. */
    public static class ParsedAnswer {
        public final List<String> ipAddresses = new ArrayList<>();
        public long ttlSeconds = 60;
    }

    public static ParsedAnswer parseResponse(byte[] data, int length) {
        ParsedAnswer result = new ParsedAnswer();
        int qdcount = readUnsignedShort(data, 4);
        int ancount = readUnsignedShort(data, 6);

        int pos = 12;
        for (int i = 0; i < qdcount; i++) {
            pos = skipName(data, pos);
            pos += 4; // QTYPE + QCLASS
        }

        boolean first = true;
        for (int i = 0; i < ancount && pos < length; i++) {
            pos = skipName(data, pos);
            int type = readUnsignedShort(data, pos);
            pos += 2;
            pos += 2; // class
            long ttl = readUnsignedInt(data, pos);
            pos += 4;
            int rdlength = readUnsignedShort(data, pos);
            pos += 2;

            if (type == TYPE_A && rdlength == 4) {
                String ip = (data[pos] & 0xFF) + "." + (data[pos + 1] & 0xFF) + "."
                        + (data[pos + 2] & 0xFF) + "." + (data[pos + 3] & 0xFF);
                result.ipAddresses.add(ip);
                if (first) {
                    result.ttlSeconds = ttl;
                    first = false;
                }
            }
            pos += rdlength;
        }
        return result;
    }

    /** Skips a (possibly compressed) name field, returning the position just past it. */
    private static int skipName(byte[] data, int pos) {
        while (true) {
            int len = data[pos] & 0xFF;
            if (len == 0) {
                return pos + 1;
            }
            if ((len & 0xC0) == 0xC0) { // compression pointer: 2 bytes total
                return pos + 2;
            }
            pos += 1 + len;
        }
    }

    private static void writeShort(ByteArrayOutputStream out, int value) {
        out.write((value >> 8) & 0xFF);
        out.write(value & 0xFF);
    }

    private static int readUnsignedShort(byte[] data, int pos) {
        return ((data[pos] & 0xFF) << 8) | (data[pos + 1] & 0xFF);
    }

    private static long readUnsignedInt(byte[] data, int pos) {
        return ((long) (data[pos] & 0xFF) << 24) | ((data[pos + 1] & 0xFF) << 16)
                | ((data[pos + 2] & 0xFF) << 8) | (data[pos + 3] & 0xFF);
    }
}
