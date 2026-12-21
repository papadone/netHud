package com.nethud.app;

import android.os.SystemClock;
import android.util.Log;

import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

final class DnsProbe implements Runnable {

    interface Listener {
        void onDnsProbeResult(
                long latency,
                int targetIndex,
                long generation,
                long attemptId);
    }

    private static final int DNS_PORT = 53;
    private static final int SOCKET_TIMEOUT_MS = 5_000;

    /*
     * По одному адресу на независимого оператора.
     *
     * Вторичные IP того же DNS-провайдера
     * намеренно не считаем отдельной целью.
     */
    private static final String[] TARGET_IPS = {
            "8.8.8.8",      // Google Public DNS
            "1.1.1.1",      // Cloudflare
            "9.9.9.9"       // Quad9
    };

    /*
     * DNS query:
     *
     * A example.com
     * recursion desired
     *
     * Transaction ID записывается перед отправкой.
     */
    private static final byte[] QUERY_TEMPLATE = {
            0x00, 0x00,
            0x01, 0x00,
            0x00, 0x01,
            0x00, 0x00,
            0x00, 0x00,
            0x00, 0x00,

            0x07,
            'e','x','a','m','p','l','e',

            0x03,
            'c','o','m',

            0x00,

            0x00, 0x01,
            0x00, 0x01
    };

    private final Listener listener;
    private final long generation;
    private final int targetIndex;
    private final long attemptId;

    private volatile DatagramSocket activeSocket;
    private volatile boolean cancelled;

    DnsProbe(
            Listener listener,
            long generation,
            int targetIndex,
            long attemptId) {

        this.listener = listener;
        this.generation = generation;
        this.targetIndex = targetIndex;
        this.attemptId = attemptId;
    }

    static int targetCount() {
        return TARGET_IPS.length;
    }

    static String targetLabel(int index) {
        if (index < 0 ||
            index >= TARGET_IPS.length) {

            return "unknown";
        }

        return TARGET_IPS[index];
    }

    void cancel() {
        cancelled = true;

        DatagramSocket socket =
                activeSocket;

        if (socket != null) {
            socket.close();
        }
    }

    @Override
    public void run() {
        if (cancelled) return;
        long latency =
                NetSnapshot.RESPONSE_LOSS;

        DatagramSocket socket = null;

        try {
            int transactionId =
                    (int)
                            (attemptId & 0xffffL);

            byte[] query =
                    QUERY_TEMPLATE.clone();

            query[0] =
                    (byte)
                            ((transactionId >>> 8)
                             & 0xff);

            query[1] =
                    (byte)
                            (transactionId & 0xff);

            InetAddress target =
                    InetAddress.getByName(
                            TARGET_IPS[targetIndex]);

            socket =
                    new DatagramSocket();

            activeSocket = socket;

            if (cancelled) return;
            socket.setSoTimeout(
                    SOCKET_TIMEOUT_MS);

            socket.connect(
                    target,
                    DNS_PORT);

            DatagramPacket request =
                    new DatagramPacket(
                            query,
                            query.length);

            byte[] responseBuffer =
                    new byte[65_535];

            DatagramPacket response =
                    new DatagramPacket(
                            responseBuffer,
                            responseBuffer.length);

            long start =
                    SystemClock.elapsedRealtime();

            if (cancelled) return;
            socket.send(request);
            socket.receive(response);

            long end =
                    SystemClock.elapsedRealtime();

            if (isMatchingResponse(
                    response,
                    transactionId)) {

                latency =
                        end - start;
            }

        } catch (Exception e) {
            if (!cancelled) {
                Log.w(
                        "NetHUD",
                        "Ошибка DNS-пробы",
                        e);
            }

            latency =
                    NetSnapshot.RESPONSE_LOSS;

        } finally {
            activeSocket = null;

            if (socket != null) {
                socket.close();
            }
        }

        if (!cancelled) {
            listener.onDnsProbeResult(
                    latency,
                    targetIndex,
                    generation,
                    attemptId);
        }
    }

    /**
     * Measures receipt of a structurally valid reply to our question, NOT domain
     * resolution. RCODE (including SERVFAIL/NXDOMAIN) and a complete TC reply
     * still prove that the resolver answered. No TCP retry or answer lookup.
     */
    private boolean isMatchingResponse(
            DatagramPacket response,
            int transactionId) {
        if (response == null) {
            return false;
        }
        byte[] buffer = response.getData();
        int offset = response.getOffset();
        int length = response.getLength();
        if (buffer == null || offset < 0 || length < 12 ||
            offset > buffer.length - length) {
            return false;
        }
        // All DNS offsets, including compression pointers, are message-relative.
        byte[] data = java.util.Arrays.copyOfRange(buffer, offset, offset + length);
        if (u16(data, 0) != transactionId ||
            (data[2] & 0x80) == 0 ||       // QR must be response
            (data[2] & 0x78) != (QUERY_TEMPLATE[2] & 0x78) ||
            (data[3] & 0x40) != 0 ||       // reserved Z; AD/CD are allowed
            u16(data, 4) != 1) {
            return false;
        }
        Names names = new Names(data);
        Name question = names.read(12, length);
        Name expected = new Names(QUERY_TEMPLATE).read(12, QUERY_TEMPLATE.length);
        if (question == null || expected == null ||
            !java.util.Arrays.equals(question.wire, expected.wire) ||
            question.end > length - 4 ||
            u16(data, question.end) != u16(QUERY_TEMPLATE, expected.end) ||
            u16(data, question.end + 2) != u16(QUERY_TEMPLATE, expected.end + 2)) {
            return false;
        }
        int cursor = question.end + 4;
        int records = u16(data, 6) + u16(data, 8) + u16(data, 10);
        for (int i = 0; i < records; i++) {
            Name owner = names.read(cursor, length);
            if (owner == null || owner.end > length - 10) {
                return false;
            }
            int type = u16(data, owner.end);
            int recordClass = u16(data, owner.end + 2);
            int size = u16(data, owner.end + 8);
            cursor = owner.end + 10;
            if (size > length - cursor ||
                !validRdata(names, type, recordClass, cursor, cursor + size)) {
                return false;
            }
            cursor += size;
        }
        // TC does not excuse a physically cut header/question/RR. A server may
        // omit whole RRs and set TC; that complete message is still a reply.
        return cursor == length;
    }

    private static int u16(byte[] data, int at) {
        return ((data[at] & 255) << 8) | (data[at + 1] & 255);
    }

    private static boolean validRdata(Names names, int type, int recordClass,
                                      int start, int end) {
        // Validate common address and name-bearing records. Unknown types are
        // opaque by design: their RDLENGTH envelope has already been checked.
        if (recordClass == 1 && (type == 1 || type == 28)) {
            return end - start == (type == 1 ? 4 : 16);
        }
        int cursor = start;
        int count;
        int tail = 0;
        switch (type) {
            case 2: case 5: case 12: case 39: count = 1; break; // NS/CNAME/PTR/DNAME
            case 6: count = 2; tail = 20; break; // SOA + five uint32
            case 15: cursor += 2; count = 1; break; // MX preference
            case 33: cursor += 6; count = 1; break; // SRV priority/weight/port
            default: return true;
        }
        for (int i = 0; i < count; i++) {
            Name name = names.read(cursor, end);
            if (name == null) {
                return false;
            }
            cursor = name.end;
        }
        return cursor == end - tail;
    }

    private static final class Name {
        final byte[] wire;
        final int end;
        Name(byte[] wire, int end) {
            this.wire = wire;
            this.end = end;
        }
    }

    /** Iterative, bounded DNS name decoder; no recursion or platform resolver. */
    private static final class Names {
        final byte[] data;
        final boolean[] boundaries;
        Names(byte[] data) {
            this.data = data;
            boundaries = new boolean[data.length];
        }

        Name read(int start, int limit) {
            if (start < 12 || start >= limit || limit > data.length) {
                return null;
            }
            byte[] wire = new byte[255];
            int used = 0;
            int cursor = start;
            int end = -1;
            int bound = limit;
            // Every step consumes a label or follows a pointer. Even malformed
            // backward cycles terminate within the packet-sized step budget.
            for (int steps = 0; steps < data.length; steps++) {
                if (cursor >= bound) {
                    return null;
                }
                int size = data[cursor] & 255;
                if ((size & 0xc0) == 0xc0) {
                    if (cursor + 1 >= bound) {
                        return null;
                    }
                    int target = ((size & 63) << 8) | (data[cursor + 1] & 255);
                    // RFC1035 compression references a prior name occurrence,
                    // never headers, label payload, a forward/self pointer.
                    if (target < 12 || target >= cursor || !boundaries[target]) {
                        return null;
                    }
                    if (end < 0) {
                        end = cursor + 2;
                    }
                    boundaries[cursor] = true;
                    cursor = target;
                    bound = data.length;
                    continue;
                }
                if ((size & 0xc0) != 0 || size > bound - cursor - 1 ||
                    used + size + 1 > wire.length) {
                    return null;
                }
                boundaries[cursor] = true;
                wire[used++] = (byte) size;
                cursor++;
                for (int i = 0; i < size; i++) {
                    int c = data[cursor++] & 255;
                    wire[used++] = (byte) (c >= 'A' && c <= 'Z' ? c + 32 : c);
                }
                if (size == 0) {
                    return new Name(java.util.Arrays.copyOf(wire, used),
                            end < 0 ? cursor : end);
                }
            }
            return null;
        }
    }
}
