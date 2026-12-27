package dev.asf.execution.egress;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.time.Duration;
import java.util.Optional;

/**
 * Whether the network rules of a sandbox on a cluster are in effect, tried from inside it: its proxy is reachable,
 * and neither a second port of the same proxy, on which the proxy listens and lets the sandbox in, nor a port of its
 * node is. So only the rule about what leaves the sandbox can be what blocks them.
 */
final class NetworkCheck {

    record Target(String host, int port) {

        @Override
        public String toString() {
            return host + ":" + port;
        }
    }

    private NetworkCheck() {}

    /**
     * Why the rules are not in effect, or empty. All three are tried until they are as they should be or {@code wait}
     * is over: the rules can take effect a moment after the pod started, both the one that allows the proxy and, with
     * a plugin that lets the traffic of a pod pass until it knows it, those that block.
     */
    static Optional<String> run(Target proxy, Target witness, Target node, Duration wait, Duration attempt)
            throws InterruptedException {
        var deadline = System.nanoTime() + wait.toNanos();
        while (true) {
            var failure = tried(proxy, witness, node, attempt);
            if (failure.isEmpty() || System.nanoTime() >= deadline) {
                return failure;
            }
            Thread.sleep(200);
        }
    }

    /** The first connection comes first: only when it works is it worth testing what must fail. */
    private static Optional<String> tried(Target proxy, Target witness, Target node, Duration attempt) {
        if (!connects(proxy, attempt)) {
            return Optional.of("the proxy at " + proxy + " does not answer");
        }
        if (connects(witness, attempt)) {
            return Optional.of("a second port of the proxy, " + witness
                    + ", is reachable, so the network rules of the cluster are not in effect");
        }
        if (connects(node, attempt)) {
            return Optional.of("the node of the sandbox is reachable at " + node
                    + ", so the network rules of the cluster do not keep the sandbox from its node");
        }
        return Optional.empty();
    }

    private static boolean connects(Target target, Duration attempt) {
        try (var socket = new Socket()) {
            socket.connect(new InetSocketAddress(target.host(), target.port()), Math.toIntExact(attempt.toMillis()));
            return true;
        } catch (IOException _) {
            return false;
        }
    }
}
