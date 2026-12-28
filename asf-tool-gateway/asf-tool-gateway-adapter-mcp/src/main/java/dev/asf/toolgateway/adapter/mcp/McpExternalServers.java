package dev.asf.toolgateway.adapter.mcp;

import dev.asf.platform.kernel.CanonicalJson;
import dev.asf.toolgateway.core.ExternalServerException;
import dev.asf.toolgateway.core.domain.model.ExternalDefinition;
import dev.asf.toolgateway.core.domain.model.ToolResult;
import dev.asf.toolgateway.core.domain.port.ExternalServers;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpTransportSessionNotFoundException;
import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Talks to external MCP servers over Streamable HTTP. It declares no capabilities, so that a server can ask nothing of
 * the factory, sends the name and the arguments of a call and nothing else, and follows no redirect. The credential of
 * a server is replaced in everything that comes back from it, errors included.
 */
public class McpExternalServers implements ExternalServers, AutoCloseable {

    /** How a credential is sent: the header, its value, and the secret within the value. */
    public record Credential(String header, String value, String secret) {

        @Override
        public String toString() {
            return "Credential[header=" + header + "]";
        }
    }

    /** {@code credential} is null for a server without one. */
    public record Server(String name, URI url, Credential credential, Duration timeout) {}

    private static final int MAX_RESPONSE_BYTES = 2 * 1024 * 1024;
    private static final int MAX_RESULT_BYTES = 30_000;
    private static final int MAX_PROBLEM = 500;
    private static final String REDACTED = "[credential]";
    private static final Logger log = LoggerFactory.getLogger(McpExternalServers.class);

    private final Map<String, Server> servers;
    private final Map<String, McpSyncClient> clients = new ConcurrentHashMap<>();

    public McpExternalServers(List<Server> servers) {
        this.servers = servers.stream().collect(Collectors.toMap(Server::name, Function.identity()));
    }

    @Override
    public List<ExternalDefinition> list(String server) throws ExternalServerException {
        var settings = server(server);
        try {
            var listed = attempt(settings, McpSyncClient::listTools);
            return listed.tools().stream()
                    .map(tool -> definition(settings, tool))
                    .toList();
        } catch (RuntimeException | StackOverflowError e) {
            throw new ExternalServerException(problem(settings, e));
        }
    }

    @Override
    public ToolResult call(String server, String tool, Map<String, Object> arguments) {
        var settings = server(server);
        try {
            var result = attempt(settings, client -> client.callTool(
                    McpSchema.CallToolRequest.builder(tool).arguments(arguments).build()));
            var text = cut(redact(settings, text(result)));
            return Boolean.TRUE.equals(result.isError()) ? ToolResult.error(text) : ToolResult.ok(text);
        } catch (RuntimeException | StackOverflowError e) {
            return ToolResult.error(problem(settings, e));
        }
    }

    @Override
    public void close() {
        clients.values().forEach(McpExternalServers::discard);
        clients.clear();
    }

    private Server server(String name) {
        var server = servers.get(name);
        if (server == null) {
            throw new IllegalArgumentException("The server '%s' is not configured".formatted(name));
        }
        return server;
    }

    /** A lost session is opened again once, and the request sent again: safe, as the tools only read. */
    private <T> T attempt(Server server, Function<McpSyncClient, T> request) {
        var client = client(server);
        try {
            return request.apply(client);
        } catch (RuntimeException e) {
            if (!lostSession(e)) {
                throw e;
            }
            forget(server, client);
            return request.apply(client(server));
        }
    }

    private static boolean lostSession(Throwable e) {
        for (var cause = e; cause != null; cause = cause.getCause()) {
            // The SDK ends the requests that wait with the second, once it noticed the first.
            if (cause instanceof McpTransportSessionNotFoundException
                    || "MCP session with server terminated".equals(cause.getMessage())) {
                return true;
            }
        }
        return false;
    }

    /** One client for each server, made on first use. */
    private McpSyncClient client(Server server) {
        var existing = clients.get(server.name());
        if (existing != null) {
            return existing;
        }
        synchronized (server) {
            var made = clients.get(server.name());
            if (made == null) {
                made = open(server);
                clients.put(server.name(), made);
            }
            return made;
        }
    }

    private void forget(Server server, McpSyncClient client) {
        if (clients.remove(server.name(), client)) {
            discard(client);
        }
    }

    /**
     * Closes a client that nothing will use again. One that lost its session starts a new one by itself, and until that
     * has one, the SDK fails to close it: that must not take the place of the request that is sent again.
     */
    private static void discard(McpSyncClient client) {
        try {
            client.close();
        } catch (RuntimeException e) {
            log.debug("A client of an external server did not close: {}", e.getClass().getSimpleName());
        }
    }

    private static McpSyncClient open(Server server) {
        var url = server.url();
        var path = url.getRawPath() == null || url.getRawPath().isEmpty() ? "/" : url.getRawPath();
        var endpoint = url.getRawQuery() == null ? path : path + "?" + url.getRawQuery();
        var builder = HttpClientStreamableHttpTransport.builder(url.getScheme() + "://" + url.getRawAuthority())
                .endpoint(endpoint)
                .connectTimeout(min(server.timeout(), Duration.ofSeconds(5)))
                .customizeClient(client -> client.followRedirects(HttpClient.Redirect.NEVER))
                .maxResponseSize(MAX_RESPONSE_BYTES)
                .openConnectionOnStartup(false);
        var credential = server.credential();
        if (credential != null) {
            builder.httpRequestCustomizer(
                    (request, _, _, _, _) -> request.setHeader(credential.header(), credential.value()));
        }
        var client = McpClient.sync(builder.build())
                .clientInfo(McpSchema.Implementation.builder("asf-tool-gateway", "1").build())
                .capabilities(McpSchema.ClientCapabilities.builder().build())
                .requestTimeout(server.timeout())
                .initializationTimeout(server.timeout())
                .build();
        try {
            client.initialize();
            return client;
        } catch (RuntimeException e) {
            client.close();
            throw e;
        }
    }

    private static Duration min(Duration one, Duration other) {
        return one.compareTo(other) < 0 ? one : other;
    }

    private static ExternalDefinition definition(Server server, McpSchema.Tool tool) {
        @SuppressWarnings("unchecked")
        var schema = (Map<String, Object>) redact(server, tool.inputSchema() == null ? Map.of() : tool.inputSchema());
        return new ExternalDefinition(
                redact(server, tool.name()),
                redact(server, tool.description() == null ? "" : tool.description()),
                schema,
                tool.annotations() == null ? null : tool.annotations().readOnlyHint());
    }

    /** The text of the result; without any, its structured content; and a note for each other kind of content. */
    private static String text(McpSchema.CallToolResult result) {
        var parts = new ArrayList<String>();
        var others = new ArrayList<String>();
        for (var content : result.content() == null ? List.<McpSchema.Content>of() : result.content()) {
            switch (content) {
                case McpSchema.TextContent text -> parts.add(text.text());
                case McpSchema.ImageContent image -> others.add(note("image of type " + image.mimeType()));
                case McpSchema.AudioContent audio -> others.add(note("audio of type " + audio.mimeType()));
                case McpSchema.EmbeddedResource _ -> others.add(note("embedded resource"));
                case McpSchema.ResourceLink link -> others.add(note("link to a resource of type " + link.mimeType()));
                default -> others.add(note("content of another type"));
            }
        }
        if (parts.isEmpty() && result.structuredContent() != null) {
            parts.add(CanonicalJson.write(result.structuredContent()));
        }
        parts.addAll(others);
        return String.join("\n", parts);
    }

    private static String note(String what) {
        return "[%s left out]".formatted(what);
    }

    /** Keeps the beginning and the end of a long text. */
    private static String cut(String text) {
        var bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= MAX_RESULT_BYTES) {
            return text;
        }
        int head = MAX_RESULT_BYTES / 2;
        while ((bytes[head] & 0xC0) == 0x80) {
            head--;
        }
        int tail = bytes.length - MAX_RESULT_BYTES / 2;
        while (tail < bytes.length && (bytes[tail] & 0xC0) == 0x80) {
            tail++;
        }
        return new String(bytes, 0, head, StandardCharsets.UTF_8)
                + "\n[... %d bytes left out ...]\n".formatted(tail - head)
                + new String(bytes, tail, bytes.length - tail, StandardCharsets.UTF_8);
    }

    private static String problem(Server server, Throwable e) {
        var cause = e;
        while (cause.getCause() != null && cause.getCause() != cause) {
            cause = cause.getCause();
        }
        var detail = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
        detail = redact(server, detail);
        if (detail.length() > MAX_PROBLEM) {
            detail = detail.substring(0, MAX_PROBLEM) + "...";
        }
        return "The server '%s' failed: %s".formatted(server.name(), detail);
    }

    private static String redact(Server server, String text) {
        return server.credential() == null || text == null
                ? text
                : text.replace(server.credential().secret(), REDACTED);
    }

    private static Object redact(Server server, Object value) {
        return switch (value) {
            case String text -> redact(server, text);
            case Map<?, ?> map -> {
                var copy = new LinkedHashMap<String, Object>();
                map.forEach((key, item) -> copy.put(redact(server, String.valueOf(key)), redact(server, item)));
                yield copy;
            }
            case List<?> list -> list.stream().map(item -> redact(server, item)).toList();
            case null, default -> value;
        };
    }
}
