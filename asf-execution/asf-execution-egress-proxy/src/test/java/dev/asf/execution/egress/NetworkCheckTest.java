package dev.asf.execution.egress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.asf.execution.egress.NetworkCheck.Target;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** A port that nothing listens on stands for one that a network rule blocks. */
class NetworkCheckTest {

    private static final Duration ATTEMPT = Duration.ofSeconds(2);

    @Test
    void passesWhenOnlyTheFirstPortAnswers() throws Exception {
        try (var proxy = listener()) {
            assertEquals(Optional.empty(), check(target(proxy), closed(), closed(), Duration.ofSeconds(5)));
        }
    }

    @Test
    void waitsForTheFirstPort() throws Exception {
        var first = closed();
        var late = Thread.startVirtualThread(() -> {
            try {
                Thread.sleep(1000);
                try (var proxy = new ServerSocket(first.port(), 5, InetAddress.getLoopbackAddress())) {
                    proxy.accept().close();
                    proxy.setSoTimeout(1000);
                    while (true) {
                        try {
                            proxy.accept().close();
                        } catch (java.net.SocketTimeoutException done) {
                            break;
                        }
                    }
                }
            } catch (IOException | InterruptedException e) {
                throw new AssertionError(e);
            }
        });

        assertEquals(Optional.empty(), check(first, closed(), closed(), Duration.ofSeconds(10)));
        late.join();
    }

    @Test
    void waitsForARuleThatTakesEffectLate() throws Exception {
        try (var proxy = listener()) {
            // Reachable at first, as if no rule was in effect yet.
            var open = listener();
            var witness = target(open);
            var later = Thread.startVirtualThread(() -> {
                try {
                    Thread.sleep(1000);
                    open.close();
                } catch (IOException | InterruptedException e) {
                    throw new AssertionError(e);
                }
            });

            assertEquals(Optional.empty(), check(target(proxy), witness, closed(), Duration.ofSeconds(10)));
            later.join();
        }
    }

    @Test
    void failsWhenTheSecondPortOfTheProxyIsReachable() throws Exception {
        var proxy = new EgressProxy(java.util.Set.of(), System.out);
        try (proxy) {
            var first = new Target("127.0.0.1", proxy.start(0));
            var second = new Target("127.0.0.1", proxy.witness(0));

            var failure = check(first, second, closed(), Duration.ofSeconds(5));

            assertTrue(failure.orElseThrow().contains("second port"), failure.toString());
        }
    }

    @Test
    void failsWhenThePortOfTheNodeIsReachable() throws Exception {
        try (var proxy = listener(); var node = listener()) {
            var failure = check(target(proxy), closed(), target(node), Duration.ofSeconds(5));

            assertTrue(failure.orElseThrow().contains("node of the sandbox"), failure.toString());
        }
    }

    @Test
    void failsWhenTheFirstPortNeverAnswers() throws Exception {
        var failure = check(closed(), closed(), closed(), Duration.ofSeconds(1));

        assertTrue(failure.orElseThrow().contains("does not answer"), failure.toString());
    }

    private static Optional<String> check(Target proxy, Target witness, Target node, Duration wait)
            throws InterruptedException {
        return NetworkCheck.run(proxy, witness, node, wait, ATTEMPT);
    }

    /** Accepts and closes, as a check that tries again would otherwise fill the queue of the socket. */
    private static ServerSocket listener() throws IOException {
        var socket = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        Thread.startVirtualThread(() -> {
            while (!socket.isClosed()) {
                try {
                    socket.accept().close();
                } catch (IOException _) {
                    return;
                }
            }
        });
        return socket;
    }

    private static Target target(ServerSocket socket) {
        return new Target("127.0.0.1", socket.getLocalPort());
    }

    private static Target closed() throws IOException {
        try (var socket = listener()) {
            return target(socket);
        }
    }
}
