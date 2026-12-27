package dev.asf.execution.egress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class EgressProxyTest {

    private final ByteArrayOutputStream output = new ByteArrayOutputStream();
    private final PrintStream log = new PrintStream(output, true, StandardCharsets.UTF_8);
    private ServerSocket echo;
    private EgressProxy proxy;

    @BeforeEach
    void startEcho() throws IOException {
        echo = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        Thread.startVirtualThread(() -> {
            while (!echo.isClosed()) {
                try {
                    var socket = echo.accept();
                    Thread.startVirtualThread(() -> {
                        try (socket) {
                            socket.getInputStream().transferTo(socket.getOutputStream());
                        } catch (IOException _) {
                            // The test ended.
                        }
                    });
                } catch (IOException _) {
                    return;
                }
            }
        });
    }

    @AfterEach
    void stop() throws IOException {
        echo.close();
        if (proxy != null) {
            proxy.close();
        }
    }

    /** Resolves every name to the echo server's loopback address and does not refuse any address. */
    private int open(String... allowed) throws IOException {
        proxy = new EgressProxy(
                Set.of(allowed).stream().map(EgressProxy.Destination::parse).collect(java.util.stream.Collectors.toSet()),
                host -> new InetAddress[] {InetAddress.getLoopbackAddress()},
                _ -> false,
                log);
        return proxy.start(0);
    }

    private String request(int port, String text) throws IOException {
        try (var socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
            socket.setSoTimeout(5000);
            socket.getOutputStream().write(text.getBytes(StandardCharsets.US_ASCII));
            socket.shutdownOutput();
            return new String(socket.getInputStream().readAllBytes(), StandardCharsets.US_ASCII);
        }
    }

    private List<String> lines() throws InterruptedException {
        Thread.sleep(100);
        return output.toString(StandardCharsets.UTF_8).lines().toList();
    }

    private static String connect(String target) {
        return "CONNECT " + target + " HTTP/1.1\r\nHost: " + target + "\r\n\r\n";
    }

    @Test
    void anAllowedHostAndPortTunnelAndAreRecorded() throws Exception {
        var port = open("registry.test:" + echo.getLocalPort());
        try (var socket = new Socket(InetAddress.getLoopbackAddress(), port)) {
            socket.setSoTimeout(5000);
            socket.getOutputStream().write(connect("REGISTRY.test:" + echo.getLocalPort()).getBytes(StandardCharsets.US_ASCII));
            var in = socket.getInputStream();
            var head = new StringBuilder();
            while (!head.toString().endsWith("\r\n\r\n")) {
                head.append((char) in.read());
            }
            assertTrue(head.toString().startsWith("HTTP/1.1 200"));
            socket.getOutputStream().write("hello".getBytes(StandardCharsets.US_ASCII));
            assertEquals("hello", new String(in.readNBytes(5), StandardCharsets.US_ASCII));
        }
        var lines = lines();
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).contains("\"decision\":\"ALLOWED\""));
        assertTrue(lines.get(0).contains("\"host\":\"registry.test\""));
        assertTrue(lines.get(0).contains("\"sequence\":1"));
    }

    @Test
    void anUnlistedHostAndAnUnlistedPortAreRefused() throws Exception {
        var port = open("registry.test");
        assertTrue(request(port, connect("other.test:443")).startsWith("HTTP/1.1 403"));
        assertTrue(request(port, connect("registry.test:8443")).startsWith("HTTP/1.1 403"));
        var lines = lines();
        assertEquals(2, lines.size());
        assertTrue(lines.get(0).contains("\"host\":\"other.test\"") && lines.get(0).contains("NOT_LISTED"));
        assertTrue(lines.get(1).contains("\"port\":8443") && lines.get(1).contains("\"decision\":\"REFUSED\""));
        assertTrue(lines.get(0).contains("\"sequence\":1") && lines.get(1).contains("\"sequence\":2"));
    }

    @Test
    void aPlainRequestIsRefused() throws Exception {
        var port = open("registry.test");
        assertTrue(request(port, "GET http://registry.test/ HTTP/1.1\r\nHost: registry.test\r\n\r\n")
                .startsWith("HTTP/1.1 403"));
        var lines = lines();
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).contains("NOT_CONNECT") && lines.get(0).contains("\"host\":\"registry.test\""));
    }

    @Test
    void privateAddressesAreRefusedEvenWhenListed() throws Exception {
        proxy = new EgressProxy(
                Set.of(EgressProxy.Destination.parse("localhost"), EgressProxy.Destination.parse("10.0.0.1")),
                InetAddress::getAllByName,
                EgressProxy::isPrivate,
                log);
        var port = proxy.start(0);
        assertTrue(request(port, connect("localhost:443")).startsWith("HTTP/1.1 403"));
        assertTrue(request(port, connect("10.0.0.1:443")).startsWith("HTTP/1.1 403"));
        var lines = lines();
        assertEquals(2, lines.size());
        lines.forEach(line -> assertTrue(line.contains("PRIVATE_ADDRESS"), line));
    }

    @Test
    void anUnresolvedNameIsRefused() throws Exception {
        proxy = new EgressProxy(
                Set.of(EgressProxy.Destination.parse("nowhere.test")),
                host -> {
                    throw new UnknownHostException(host);
                },
                _ -> false,
                log);
        var port = proxy.start(0);
        assertTrue(request(port, connect("nowhere.test:443")).startsWith("HTTP/1.1 502"));
        assertTrue(lines().get(0).contains("UNRESOLVED"));
    }

    @Test
    void theRangesThatReachInternalServicesArePrivate() throws Exception {
        for (var address : List.of(
                "127.0.0.1", "10.1.2.3", "172.16.0.1", "192.168.1.1", "169.254.1.1", "100.64.0.1", "0.0.0.0",
                "224.0.0.1", "::1", "fe80::1", "fd00::1", "::ffff:10.0.0.1")) {
            assertTrue(EgressProxy.isPrivate(InetAddress.getByName(address)), address);
        }
        assertFalse(EgressProxy.isPrivate(InetAddress.getByName("93.184.216.34")));
        assertFalse(EgressProxy.isPrivate(InetAddress.getByName("2606:2800:220:1:248:1893:25c8:1946")));
    }

    @Test
    void destinationsParse() {
        assertEquals(new EgressProxy.Destination("a.b", 443), EgressProxy.Destination.parse("A.b"));
        assertEquals(new EgressProxy.Destination("a.b", 8080), EgressProxy.Destination.parse("a.b:8080"));
        assertEquals(new EgressProxy.Destination("::1", 443), EgressProxy.Destination.parse("[::1]"));
    }

    @Test
    void recordsNothingForAConnectionThatSendsNothing() throws Exception {
        var port = open("example.com");

        assertEquals("", request(port, ""));

        assertEquals(List.of(), lines());
    }
}
