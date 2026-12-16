package dev.asf.agentworker.adapter.mcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.sun.net.httpserver.HttpServer;
import dev.asf.agentexecution.api.AgentTask;
import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentworker.core.ToolsUnavailableException;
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
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

class McpToolboxTest {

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
            var run = new ClaimedRun(
                    new RunId(UUID.randomUUID()),
                    1,
                    "token",
                    new AgentTask(new WorkItemId(UUID.randomUUID()), "implement", "coder", "demo", "Do it"),
                    List.of(),
                    Duration.ofMinutes(1));

            try (var _ = Context.current().with(span).makeCurrent()) {
                assertThrows(ToolsUnavailableException.class, () -> toolbox.open(run));
            }

            assertEquals("00-0123456789abcdef0123456789abcdef-0123456789abcdef-01", traceparent.get());
        } finally {
            gateway.stop(0);
        }
    }
}
