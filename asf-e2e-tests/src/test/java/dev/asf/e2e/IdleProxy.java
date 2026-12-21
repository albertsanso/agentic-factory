package dev.asf.e2e;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Passes connections on to a local port and cuts each one on which nothing was sent in either direction for the idle
 * timeout, as a proxy or a load balancer does. An end of one side ends the other.
 */
final class IdleProxy implements AutoCloseable {

    private final ServerSocket server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
    private final int target;
    private final Duration idleTimeout;

    IdleProxy(int target, Duration idleTimeout) throws IOException {
        this.target = target;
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
                var receiver = new Socket("localhost", target)) {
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
