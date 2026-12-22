package dev.asf.agentworker.adapter.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.sun.net.httpserver.HttpServer;
import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentworker.core.ToolsUnavailableException;
import dev.asf.llmgateway.api.ToolCall;
import dev.asf.llmgateway.api.ToolOutput;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.SpanContext;
import io.opentelemetry.api.trace.TraceFlags;
import io.opentelemetry.api.trace.TraceState;
import io.opentelemetry.api.trace.propagation.W3CTraceContextPropagator;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.propagation.ContextPropagators;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class McpToolboxTest {

    @Test
    void sendsTheIdOfTheCallAlsoWithARepeatedRequest() throws IOException {
        var json = new JsonMapper();
        var ids = new CopyOnWriteArrayList<String>();
        var gateway = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        gateway.createContext("/", exchange -> {
            var bytes = exchange.getRequestBody().readAllBytes();
            var request = bytes.length == 0 ? null : json.readTree(bytes);
            if (request == null || !request.has("id")) {
                // A notification, or a request to open a stream.
                exchange.sendResponseHeaders(request == null ? 405 : 202, -1);
                exchange.close();
                return;
            }
            var result = switch (request.get("method").asString()) {
                case "initialize" -> """
                        {"protocolVersion": "2025-06-18", "capabilities": {"tools": {}},\
                         "serverInfo": {"name": "gateway", "version": "1"}}""";
                case "tools/list" -> """
                        {"tools": [{"name": "read_file", "inputSchema": {"type": "object"}}]}""";
                default -> {
                    ids.add(request.get("params").get("_meta").get("asf/call-id").asString());
                    yield """
                            {"content": [{"type": "text", "text": "read"}], "isError": false}""";
                }
            };
            var body = "{\"jsonrpc\": \"2.0\", \"id\": %s, \"result\": %s}"
                    .formatted(request.get("id"), result)
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        gateway.start();
        try {
            var toolbox = new McpToolbox(
                    URI.create("http://127.0.0.1:" + gateway.getAddress().getPort()), Duration.ofSeconds(5));
            var call = new ToolCall("toolu_1", "read_file", Map.of("path", "a"));

            try (var tools = toolbox.open(run())) {
                assertEquals(new ToolOutput("toolu_1", "read", false), tools.call(call));
                tools.call(call);
            }

            assertEquals(List.of("toolu_1", "toolu_1"), ids);
        } finally {
            gateway.stop(0);
        }
    }

    @Test
    void asksForTheContextPackOnlyFromAGatewayWithPrompts() throws IOException {
        // A gateway of an older release, one without a pack for the run, and one with a pack.
        assertEquals(Optional.empty(), pack(null));
        assertEquals(Optional.empty(), pack("[]"));
        assertEquals(Optional.of("the pack"), pack("""
                [{"role": "user", "content": {"type": "text", "text": "the pack"}}]"""));
        assertThrows(ToolsUnavailableException.class, () -> pack("broken"));
    }

    /** The pack from a gateway that answers with these messages; null: it has no prompts. */
    private static Optional<String> pack(String messages) throws IOException {
        var json = new JsonMapper();
        var tasks = new CopyOnWriteArrayList<String>();
        var gateway = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        gateway.createContext("/", exchange -> {
            var bytes = exchange.getRequestBody().readAllBytes();
            var request = bytes.length == 0 ? null : json.readTree(bytes);
            if (request == null || !request.has("id")) {
                exchange.sendResponseHeaders(request == null ? 405 : 202, -1);
                exchange.close();
                return;
            }
            String answer = switch (request.get("method").asString()) {
                case "initialize" -> """
                        "result": {"protocolVersion": "2025-06-18", "capabilities": {"tools": {}%s},\
                         "serverInfo": {"name": "gateway", "version": "1"}}"""
                        .formatted(messages == null ? "" : ", \"prompts\": {}");
                case "tools/list" -> "\"result\": {\"tools\": []}";
                default -> {
                    tasks.add(request.get("params").get("name").asString() + " "
                            + request.get("params").get("arguments").get("task").asString());
                    yield messages.equals("broken")
                            ? "\"error\": {\"code\": -32603, \"message\": \"down\"}"
                            : "\"result\": {\"messages\": %s}".formatted(messages);
                }
            };
            var body = "{\"jsonrpc\": \"2.0\", \"id\": %s, %s}"
                    .formatted(request.get("id"), answer)
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        gateway.start();
        try {
            var toolbox = new McpToolbox(
                    URI.create("http://127.0.0.1:" + gateway.getAddress().getPort()), Duration.ofSeconds(5));
            try (var tools = toolbox.open(run())) {
                var pack = tools.contextPack("Do it");
                assertEquals(messages == null ? List.of() : List.of("context-pack Do it"), tasks);
                return pack;
            }
        } finally {
            gateway.stop(0);
        }
    }

    private static ClaimedRun run() {
        return new ClaimedRun(
                new RunId(UUID.randomUUID()),
                1,
                "token",
                new AgentTask(new WorkItemId(UUID.randomUUID()), "implement", "coder", "demo", "Do it", "prompt"),
                List.of(),
                Duration.ofMinutes(1));
    }

    @Test
    void sendsTheTraceOfTheCallingThreadWithItsRequests() throws IOException {
        var traceparent = new AtomicReference<String>();
        var gateway = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        gateway.createContext("/", exchange -> {
            traceparent.compareAndSet(null, exchange.getRequestHeaders().getFirst("traceparent"));
            exchange.sendResponseHeaders(500, -1);
            exchange.close();
        });
        gateway.start();
        try {
            var toolbox = new McpToolbox(
                    URI.create("http://127.0.0.1:" + gateway.getAddress().getPort()),
                    Duration.ofSeconds(5),
                    ContextPropagators.create(W3CTraceContextPropagator.getInstance()));
            var span = Span.wrap(SpanContext.create(
                    "0123456789abcdef0123456789abcdef",
                    "0123456789abcdef",
                    TraceFlags.getSampled(),
                    TraceState.getDefault()));

            try (var _ = Context.current().with(span).makeCurrent()) {
                assertThrows(ToolsUnavailableException.class, () -> toolbox.open(run()));
            }

            assertEquals("00-0123456789abcdef0123456789abcdef-0123456789abcdef-01", traceparent.get());
        } finally {
            gateway.stop(0);
        }
    }
}
