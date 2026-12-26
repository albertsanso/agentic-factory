package dev.asf.toolgateway.adapter.mcp;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.asf.platform.kernel.CanonicalJson;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/** Speaks enough of MCP over Streamable HTTP to misbehave on demand. */
public final class FakeMcpServer implements AutoCloseable {

    public record Request(String method, Map<String, List<String>> headers, String body) {}

    private static final Pattern ID = Pattern.compile("\"id\"\\s*:\\s*(\"[^\"]*\"|\\d+)");
    private static final Pattern METHOD = Pattern.compile("\"method\"\\s*:\\s*\"([^\"]*)\"");

    public final List<Request> requests = new CopyOnWriteArrayList<>();
    /** Each page of tools, as JSON objects. */
    public final List<List<String>> pages = new ArrayList<>();
    /** The result of a call, as JSON. */
    public volatile String result = "{\"content\": [{\"type\": \"text\", \"text\": \"found\"}]}";
    public volatile long delayMillis;
    public volatile String redirectTo;
    public volatile int status;
    public volatile String errorBody;
    /** While set, every request is answered with an error. */
    public volatile boolean unavailable;
    private volatile String session = UUID.randomUUID().toString();

    private final HttpServer server;

    public FakeMcpServer() throws IOException {
        this(InetAddress.getLoopbackAddress());
    }

    /** Listens on this address: containers reach the host only through one that is not the loopback. */
    public FakeMcpServer(InetAddress address) throws IOException {
        server = HttpServer.create(new InetSocketAddress(address, 0), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/mcp", this::handle);
        server.start();
    }

    public int port() {
        return server.getAddress().getPort();
    }

    public URI url() {
        return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/mcp");
    }

    /** As after a restart: the session of the client is unknown. */
    public void forgetSession() {
        session = UUID.randomUUID().toString();
    }

    public static String tool(String name, String description) {
        return CanonicalJson.write(Map.of(
                "name", name,
                "description", description,
                "inputSchema", Map.of("type", "object", "properties", Map.of("query", Map.of("type", "string"))),
                "annotations", Map.of("readOnlyHint", true)));
    }

    private void handle(HttpExchange exchange) throws IOException {
        var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        requests.add(new Request(exchange.getRequestMethod(), Map.copyOf(exchange.getRequestHeaders()), body));
        if (unavailable) {
            send(exchange, 503, "");
            return;
        }
        if (!exchange.getRequestMethod().equals("POST")) {
            send(exchange, exchange.getRequestMethod().equals("DELETE") ? 200 : 405, null);
            return;
        }
        var method = METHOD.matcher(body);
        var name = method.find() ? method.group(1) : "";
        var id = ID.matcher(body);
        if (!id.find()) {
            send(exchange, 202, null);
            return;
        }
        if (!name.equals("initialize") && !session.equals(exchange.getRequestHeaders().getFirst("Mcp-Session-Id"))) {
            send(exchange, 404, "");
            return;
        }
        if (name.equals("tools/call")) {
            sleep();
            if (redirectTo != null) {
                exchange.getResponseHeaders().set("Location", redirectTo);
                send(exchange, 307, "");
                return;
            }
            if (status != 0) {
                send(exchange, status, errorBody);
                return;
            }
        }
        var answer = switch (name) {
            case "initialize" -> {
                exchange.getResponseHeaders().set("Mcp-Session-Id", session);
                yield "{\"protocolVersion\": \"2025-06-18\", \"capabilities\": {\"tools\": {}},"
                        + " \"serverInfo\": {\"name\": \"fake\", \"version\": \"1\"}}";
            }
            case "tools/list" -> page(body);
            case "tools/call" -> result;
            default -> "{}";
        };
        send(exchange, 200, "{\"jsonrpc\": \"2.0\", \"id\": " + id.group(1) + ", \"result\": " + answer + "}");
    }

    private String page(String body) {
        var cursor = Pattern.compile("\"cursor\"\\s*:\\s*\"(\\d+)\"").matcher(body);
        int page = cursor.find() ? Integer.parseInt(cursor.group(1)) : 0;
        var next = page + 1 < pages.size() ? ", \"nextCursor\": \"" + (page + 1) + "\"" : "";
        return "{\"tools\": [" + String.join(",", pages.isEmpty() ? List.of() : pages.get(page)) + "]" + next + "}";
    }

    private void sleep() {
        try {
            Thread.sleep(delayMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void send(HttpExchange exchange, int status, String body) throws IOException {
        var bytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
        if (body != null) {
            exchange.getResponseHeaders().set("Content-Type", "application/json");
        }
        exchange.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        if (bytes.length > 0) {
            exchange.getResponseBody().write(bytes);
        }
        exchange.close();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
