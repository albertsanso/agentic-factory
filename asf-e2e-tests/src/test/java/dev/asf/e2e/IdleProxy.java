package dev.asf.e2e;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Passes connections on to a local port and cuts each one on which nothing was sent in either direction for the idle
 * timeout, as a proxy or a load balancer does. An end of one side ends the other. With several ports it passes
 * connections on in turn and leaves out those that nobody listens on. It repeats nothing: a caller whose connection was
 * open when its receiver died loses it.
 */
final class IdleProxy implements AutoCloseable {

    private final ServerSocket server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
    private final List<Integer> targets;
    private final AtomicInteger next = new AtomicInteger();
    private final Duration idleTimeout;

    IdleProxy(int target, Duration idleTimeout) throws IOException {
        this(List.of(target), idleTimeout);
    }

    IdleProxy(List<Integer> targets, Duration idleTimeout) throws IOException {
        this.targets = List.copyOf(targets);
        this.idleTimeout = idleTimeout;
        Thread.ofPlatform().daemon().name("idle-proxy").start(this::accept);
    }

    String url() {
        return "http://localhost:" + server.getLocalPort();
    }

    private void accept() {
        while (!server.isClosed()) {
            try {
                var caller = server.accept();
                Thread.ofVirtual().start(() -> connect(caller));
            } catch (IOException e) {
                // Closed with the factory.
            }
        }
    }

    private void connect(Socket caller) {
        try (caller;
                var receiver = receiver()) {
            var lastData = new AtomicLong(System.nanoTime());
            var back = Thread.ofVirtual().start(() -> pass(receiver, caller, lastData));
            pass(caller, receiver, lastData);
            back.join();
        } catch (IOException e) {
            // The receiver is down, so the caller loses the connection.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private Socket receiver() throws IOException {
        int first = next.getAndIncrement();
        for (int i = 0; ; i++) {
            try {
                return new Socket("localhost", targets.get(Math.floorMod(first + i, targets.size())));
            } catch (IOException e) {
                if (i == targets.size() - 1) {
                    throw e;
                }
            }
        }
    }

    /** Until one side ends or both have been silent too long; then closes both. */
    private void pass(Socket from, Socket to, AtomicLong lastData) {
        var bytes = new byte[8192];
        try (from; to) {
            from.setSoTimeout(100);
            while (System.nanoTime() - lastData.get() < idleTimeout.toNanos()) {
                try {
                    int read = from.getInputStream().read(bytes);
                    if (read < 0) {
                        return;
                    }
                    lastData.set(System.nanoTime());
                    to.getOutputStream().write(bytes, 0, read);
                } catch (SocketTimeoutException e) {
                    // Looks at the clock again.
                }
            }
        } catch (IOException e) {
            // The other direction closed the sockets, or a side reset its connection.
        }
    }

    @Override
    public void close() throws IOException {
        server.close();
    }
}
