package dev.asf.execution.egress;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;

/**
 * An HTTP proxy that accepts {@code CONNECT} only and tunnels the bytes without reading them: TLS is never opened.
 * A destination must be on the allow-list, and the address it resolves to must not be a private one; the proxy
 * connects to the address it checked, so a second lookup cannot give a different answer. Each decision is one JSON
 * line on the output.
 */
public final class EgressProxy implements AutoCloseable {

    /** A name resolver, replaceable in tests. */
    public interface Resolver {
        InetAddress[] resolve(String host) throws UnknownHostException;
    }

    /** An allowed destination; the host is in lower case. */
    public record Destination(String host, int port) {

        /** Parses {@code host} or {@code host:port}; the port defaults to 443. */
        public static Destination parse(String text) {
            var value = text.strip().toLowerCase(Locale.ROOT);
            if (value.startsWith("[")) {
                var end = value.indexOf(']');
                if (end < 0) {
                    throw new IllegalArgumentException("Not a destination: " + text);
                }
                var rest = value.substring(end + 1);
                return new Destination(value.substring(1, end), rest.isEmpty() ? 443 : port(rest.substring(1), text));
            }
            var colon = value.lastIndexOf(':');
            if (colon < 0) {
                return check(new Destination(value, 443), text);
            }
            return check(new Destination(value.substring(0, colon), port(value.substring(colon + 1), text)), text);
        }

        private static Destination check(Destination destination, String text) {
            if (destination.host().isEmpty()) {
                throw new IllegalArgumentException("Not a destination: " + text);
            }
            return destination;
        }

        private static int port(String text, String whole) {
            try {
                var port = Integer.parseInt(text);
                if (port < 1 || port > 65535) {
                    throw new IllegalArgumentException("Not a destination: " + whole);
                }
                return port;
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Not a destination: " + whole);
            }
        }
    }

    private static final int MAX_HEADER_BYTES = 8192;
    private static final int CONNECT_TIMEOUT_MILLIS = 10_000;

    private final Set<Destination> allowed;
    private final Resolver resolver;
    private final Predicate<InetAddress> refusedAddress;
    private final PrintStream log;
    private final AtomicLong sequence = new AtomicLong();
    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
    private ServerSocket server;
    private ServerSocket witness;

    public EgressProxy(Set<Destination> allowed, PrintStream log) {
        this(allowed, InetAddress::getAllByName, EgressProxy::isPrivate, log);
    }

    EgressProxy(
            Set<Destination> allowed, Resolver resolver, Predicate<InetAddress> refusedAddress, PrintStream log) {
        this.allowed = Set.copyOf(allowed);
        this.resolver = resolver;
        this.refusedAddress = refusedAddress;
        this.log = log;
    }

    /** Listens on all addresses of the container; returns the port. */
    public int start(int port) throws IOException {
        server = new ServerSocket(port);
        Thread.ofPlatform().daemon().name("egress-accept").start(this::accept);
        return server.getLocalPort();
    }

    /**
     * Also listens on {@code port} and closes each connection at once. A sandbox must not get there: that the same
     * process answers on the other port shows that only a network rule can be what keeps it away. Returns the port.
     */
    public int witness(int port) throws IOException {
        witness = new ServerSocket(port);
        var listening = witness;
        Thread.ofPlatform().daemon().name("egress-witness").start(() -> {
            while (!listening.isClosed()) {
                try {
                    listening.accept().close();
                } catch (IOException _) {
                    return;
                }
            }
        });
        return listening.getLocalPort();
    }

    private void accept() {
        while (!server.isClosed()) {
            try {
                var client = server.accept();
                threads.execute(() -> serve(client));
            } catch (IOException _) {
                return;
            }
        }
    }

    @Override
    public void close() {
        try {
            if (server != null) {
                server.close();
            }
            if (witness != null) {
                witness.close();
            }
        } catch (IOException _) {
            // Closing is best effort.
        }
        threads.shutdownNow();
    }

    private void serve(Socket client) {
        try (client) {
            client.setSoTimeout(30_000);
            var line = requestLine(client.getInputStream());
            // A connection that is closed without a byte asks for nothing, such as the check of the network.
            if (line == null) {
                return;
            }
            var out = client.getOutputStream();
            var parts = line.split(" ");
            if (parts.length < 2 || !parts[0].equals("CONNECT")) {
                var target = parts.length > 1 ? parts[1] : "";
                record(hostOf(target), portOf(target), "REFUSED", "NOT_CONNECT");
                reply(out, "403 Forbidden");
                return;
            }
            Destination destination;
            try {
                destination = Destination.parse(parts[1]);
            } catch (IllegalArgumentException e) {
                record(parts[1], 0, "REFUSED", "NOT_LISTED");
                reply(out, "403 Forbidden");
                return;
            }
            if (!allowed.contains(destination)) {
                record(destination.host(), destination.port(), "REFUSED", "NOT_LISTED");
                reply(out, "403 Forbidden");
                return;
            }
            InetAddress[] addresses;
            try {
                addresses = resolver.resolve(destination.host());
            } catch (UnknownHostException e) {
                record(destination.host(), destination.port(), "REFUSED", "UNRESOLVED");
                reply(out, "502 Bad Gateway");
                return;
            }
            for (var address : addresses) {
                if (refusedAddress.test(address)) {
                    record(destination.host(), destination.port(), "REFUSED", "PRIVATE_ADDRESS");
                    reply(out, "403 Forbidden");
                    return;
                }
            }
            var upstream = connect(addresses, destination.port());
            if (upstream == null) {
                record(destination.host(), destination.port(), "REFUSED", "UNRESOLVED");
                reply(out, "502 Bad Gateway");
                return;
            }
            try (upstream) {
                record(destination.host(), destination.port(), "ALLOWED", "LISTED");
                out.write("HTTP/1.1 200 Connection Established\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                out.flush();
                client.setSoTimeout(0);
                tunnel(client, upstream);
            }
        } catch (IOException _) {
            // A client that goes away is not an error of the proxy.
        }
    }

    private static Socket connect(InetAddress[] addresses, int port) {
        for (var address : addresses) {
            var socket = new Socket();
            try {
                socket.connect(new InetSocketAddress(address, port), CONNECT_TIMEOUT_MILLIS);
                return socket;
            } catch (IOException _) {
                try {
                    socket.close();
                } catch (IOException _) {
                    // Nothing to do.
                }
            }
        }
        return null;
    }

    private void tunnel(Socket client, Socket upstream) {
        var back = threads.submit(() -> pipe(upstream, client));
        pipe(client, upstream);
        try {
            back.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception _) {
            // Ended with the connection.
        }
    }

    private static void pipe(Socket from, Socket to) {
        try {
            from.getInputStream().transferTo(to.getOutputStream());
            to.shutdownOutput();
        } catch (IOException _) {
            try {
                to.close();
            } catch (IOException _) {
                // Nothing to do.
            }
        }
    }

    /**
     * Reads up to the empty line that ends the headers, one byte at a time so no tunnel byte is consumed, and returns the
     * first line: empty if the headers are too long, and null if nothing was sent.
     */
    private static String requestLine(InputStream in) throws IOException {
        var line = new StringBuilder();
        String first = null;
        int count = 0;
        int ch;
        while ((ch = in.read()) >= 0) {
            if (++count > MAX_HEADER_BYTES) {
                return "";
            }
            if (ch == '\n') {
                var text = line.toString().strip();
                if (first == null) {
                    first = text;
                } else if (text.isEmpty()) {
                    return first;
                }
                line.setLength(0);
            } else if (ch != '\r') {
                line.append((char) ch);
            }
        }
        return first != null || count == 0 ? first : "";
    }

    private static void reply(OutputStream out, String status) throws IOException {
        out.write(("HTTP/1.1 " + status + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        out.flush();
    }

    private static String hostOf(String target) {
        try {
            if (target.contains("://")) {
                var host = java.net.URI.create(target).getHost();
                return host == null ? "" : host.toLowerCase(Locale.ROOT);
            }
            return Destination.parse(target).host();
        } catch (RuntimeException _) {
            return "";
        }
    }

    private static int portOf(String target) {
        try {
            if (target.contains("://")) {
                var uri = java.net.URI.create(target);
                return uri.getPort() > 0 ? uri.getPort() : "https".equals(uri.getScheme()) ? 443 : 80;
            }
            return Destination.parse(target).port();
        } catch (RuntimeException _) {
            return 0;
        }
    }

    private synchronized void record(String host, int port, String decision, String reason) {
        log.println("{\"sequence\":%d,\"time\":\"%s\",\"host\":\"%s\",\"port\":%d,\"decision\":\"%s\",\"reason\":\"%s\"}"
                .formatted(sequence.incrementAndGet(), Instant.now(), escape(host), port, decision, reason));
        log.flush();
    }

    private static String escape(String text) {
        var result = new StringBuilder();
        for (var c : text.toCharArray()) {
            if (c == '"' || c == '\\') {
                result.append('\\').append(c);
            } else if (c < 0x20 || c > 0x7e) {
                result.append("\\u%04x".formatted((int) c));
            } else {
                result.append(c);
            }
        }
        return result.toString();
    }

    /** Loopback, private, link-local, unique-local, carrier-grade NAT, multicast and unspecified addresses. */
    static boolean isPrivate(InetAddress address) {
        if (address.isLoopbackAddress()
                || address.isAnyLocalAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        var bytes = address.getAddress();
        if (address instanceof Inet4Address) {
            var first = bytes[0] & 0xff;
            var second = bytes[1] & 0xff;
            return first == 0
                    || (first == 100 && second >= 64 && second <= 127)
                    || (first == 192 && second == 0 && (bytes[2] & 0xff) == 0)
                    || (first == 198 && (second == 18 || second == 19))
                    || first >= 240;
        }
        if (address instanceof Inet6Address) {
            // Unique-local fc00::/7; the site-local, link-local and loopback ranges are tested above.
            return (bytes[0] & 0xfe) == 0xfc;
        }
        return false;
    }
}
