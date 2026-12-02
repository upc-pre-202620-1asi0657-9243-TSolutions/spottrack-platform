package com.spottrack.platform.monitoring.infrastructure.messaging.mqtt;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Just enough of an MQTT 3.1.1 broker for real Paho clients: CONNACK, SUBACK and PINGRESP.
 * It can play dead (accepts then closes every connection) and drop its clients, like a broker
 * that is stopped and started again.
 */
class FakeMqttBroker implements AutoCloseable {
    private final ServerSocket server;
    private final List<Socket> clients = new CopyOnWriteArrayList<>();
    /** Topic filters of every SUBACKed SUBSCRIBE, one entry per packet. */
    final List<List<String>> subscriptions = new CopyOnWriteArrayList<>();
    final AtomicInteger connects = new AtomicInteger();
    private final AtomicInteger subscribesToDrop = new AtomicInteger();
    private final AtomicInteger connectsToIgnore = new AtomicInteger();
    private volatile boolean down;
    private volatile boolean closed;

    FakeMqttBroker() throws IOException {
        server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
        Thread.ofPlatform().daemon().name("fake-mqtt-accept").start(this::acceptLoop);
    }

    String url() {
        return "tcp://127.0.0.1:" + server.getLocalPort();
    }

    /** Stops: drops every client and refuses new ones until {@link #start()}. */
    void stop() {
        down = true;
        clients.forEach(FakeMqttBroker::closeQuietly);
        clients.clear();
    }

    void start() {
        down = false;
    }

    /** The next {@code count} SUBSCRIBE packets get no SUBACK: the connection is dropped instead. */
    void dropConnectionOnNextSubscribes(int count) {
        subscribesToDrop.set(count);
    }

    /**
     * The next {@code count} CONNECT packets are never answered and their connections stay open:
     * a broker that vanished without a reset right after accepting the connection.
     */
    void ignoreNextConnects(int count) {
        connectsToIgnore.set(count);
    }

    private void acceptLoop() {
        while (!closed) {
            try {
                var socket = server.accept();
                if (down) {
                    closeQuietly(socket);
                    continue;
                }
                clients.add(socket);
                Thread.ofPlatform().daemon().name("fake-mqtt-client").start(() -> serve(socket));
            } catch (IOException e) {
                if (!closed) continue;
                return;
            }
        }
    }

    private void serve(Socket socket) {
        try (socket) {
            var in = new DataInputStream(socket.getInputStream());
            var out = socket.getOutputStream();
            while (true) {
                int header = in.readUnsignedByte();
                var body = new byte[remainingLength(in)];
                in.readFully(body);
                switch (header >> 4) {
                    case 1 -> { // CONNECT
                        connects.incrementAndGet();
                        if (connectsToIgnore.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
                            while (in.read() != -1) {
                                // black hole: swallow everything, answer nothing
                            }
                            return;
                        }
                        write(out, 0x20, 0x00, 0x00);
                    }
                    case 8 -> { // SUBSCRIBE
                        if (subscribesToDrop.getAndUpdate(n -> Math.max(0, n - 1)) > 0) return;
                        var filters = filtersOf(body);
                        subscriptions.add(filters);
                        var suback = new byte[2 + filters.size()];
                        suback[0] = body[0];
                        suback[1] = body[1];
                        for (int i = 2; i < suback.length; i++) suback[i] = 1;
                        write(out, 0x90, suback);
                    }
                    case 12 -> write(out, 0xD0); // PINGREQ
                    case 14 -> { // DISCONNECT
                        return;
                    }
                    default -> { // acknowledgements of the client: nothing to answer
                    }
                }
            }
        } catch (EOFException e) {
            // client went away
        } catch (IOException e) {
            // dropped by stop()
        } finally {
            clients.remove(socket);
        }
    }

    private static List<String> filtersOf(byte[] body) {
        var filters = new ArrayList<String>();
        int i = 2; // packet id
        while (i < body.length) {
            int length = ((body[i] & 0xFF) << 8) | (body[i + 1] & 0xFF);
            filters.add(new String(body, i + 2, length, StandardCharsets.UTF_8));
            i += 2 + length + 1; // filter + requested QoS
        }
        return filters;
    }

    private static int remainingLength(DataInputStream in) throws IOException {
        int value = 0;
        int multiplier = 1;
        int digit;
        do {
            digit = in.readUnsignedByte();
            value += (digit & 0x7F) * multiplier;
            multiplier *= 128;
        } while ((digit & 0x80) != 0);
        return value;
    }

    private static synchronized void write(OutputStream out, int header, int... body) throws IOException {
        var bytes = new byte[body.length];
        for (int i = 0; i < body.length; i++) bytes[i] = (byte) body[i];
        write(out, header, bytes);
    }

    private static synchronized void write(OutputStream out, int header, byte[] body) throws IOException {
        out.write(header);
        out.write(body.length); // the packets answered here are always shorter than 128 bytes
        out.write(body);
        out.flush();
    }

    private static void closeQuietly(Socket socket) {
        try {
            socket.close();
        } catch (IOException ignored) {
            // already closed
        }
    }

    @Override
    public void close() throws IOException {
        closed = true;
        stop();
        server.close();
    }
}
