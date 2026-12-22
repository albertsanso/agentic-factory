package dev.asf.agentworker.adapter.mcp;

import dev.asf.agentexecution.api.ClaimedRun;
import dev.asf.agentworker.core.ToolsUnavailableException;
import dev.asf.agentworker.core.domain.port.Toolbox;
import dev.asf.llmgateway.api.ToolCall;
import dev.asf.llmgateway.api.ToolOutput;
import dev.asf.llmgateway.api.ToolSpec;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.opentelemetry.context.Context;
import io.opentelemetry.context.propagation.ContextPropagators;
import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** Connects to the tool gateway as a plain MCP client, with the token of the run. */
public class McpToolbox implements Toolbox {

    private static final String TRACE = "trace";
    private static final String CONTEXT_PACK = "context-pack";
    /** Tells the gateway which call of the model this is, so that a repeated request runs nothing again. */
    private static final String CALL_ID = "asf/call-id";

    private final URI gateway;
    private final Duration timeout;

    private final ContextPropagators propagators;

    public McpToolbox(URI gateway, Duration timeout) {
        this(gateway, timeout, ContextPropagators.noop());
    }

    /** {@code propagators} send the trace of the calling thread with each request. */
    public McpToolbox(URI gateway, Duration timeout, ContextPropagators propagators) {
        this.propagators = propagators;
        this.gateway = gateway;
        this.timeout = timeout;
    }

    @Override
    public Session open(ClaimedRun run) {
        var transport = HttpClientStreamableHttpTransport.builder(gateway.toString())
                .connectTimeout(Duration.ofSeconds(5))
                .httpRequestCustomizer((request, _, _, _, context) -> {
                    request.setHeader("Authorization", "Bearer " + run.token());
                    if (context.get(TRACE) instanceof Map<?, ?> trace) {
                        trace.forEach((name, value) -> request.setHeader((String) name, (String) value));
                    }
                })
                .build();
        var client = McpClient.sync(transport)
                .clientInfo(new McpSchema.Implementation("asf-agent-worker", "1"))
                .requestTimeout(timeout)
                // Asked on the calling thread; the request may be sent from another.
                .transportContextProvider(() -> McpTransportContext.create(Map.of(TRACE, trace())))
                .build();
        try {
            guard(client::initialize);
            var tools = guard(client::listTools).tools().stream()
                    .map(tool -> new ToolSpec(tool.name(), tool.description(), tool.inputSchema()))
                    .toList();
            var capabilities = client.getServerCapabilities();
            return new McpSession(client, tools, capabilities != null && capabilities.prompts() != null);
        } catch (RuntimeException e) {
            client.close();
            throw e;
        }
    }

    private Map<String, String> trace() {
        var headers = new HashMap<String, String>();
        propagators.getTextMapPropagator().inject(Context.current(), headers, Map::put);
        return headers;
    }

    private record McpSession(McpSyncClient client, List<ToolSpec> tools, boolean prompts) implements Session {

        @Override
        public Optional<String> contextPack(String task) {
            // A gateway of an older release has no prompts, and asking it for one would look as if it had failed.
            if (!prompts) {
                return Optional.empty();
            }
            var result = guard(() -> client.getPrompt(McpSchema.GetPromptRequest.builder(CONTEXT_PACK)
                    .arguments(Map.of("task", task))
                    .build()));
            var text = result.messages().stream()
                    .map(McpSchema.PromptMessage::content)
                    .filter(TextContent.class::isInstance)
                    .map(content -> ((TextContent) content).text())
                    .collect(Collectors.joining("\n"));
            return text.isEmpty() ? Optional.empty() : Optional.of(text);
        }

        @Override
        public ToolOutput call(ToolCall call) {
            // For MCP this is a protocol error, which would look as if the gateway had failed.
            if (tools.stream().noneMatch(tool -> tool.name().equals(call.name()))) {
                return new ToolOutput(call.id(), "There is no tool named '%s'".formatted(call.name()), true);
            }
            var result = guard(() -> client.callTool(CallToolRequest.builder(call.name())
                    .arguments(call.arguments())
                    .meta(Map.of(CALL_ID, call.id()))
                    .build()));
            var text = result.content().stream()
                    .filter(TextContent.class::isInstance)
                    .map(content -> ((TextContent) content).text())
                    .collect(Collectors.joining("\n"));
            return new ToolOutput(call.id(), text, Boolean.TRUE.equals(result.isError()));
        }

        @Override
        public void close() {
            client.close();
        }
    }

    private static <T> T guard(Supplier<T> request) {
        try {
            return request.get();
        } catch (RuntimeException e) {
            throw new ToolsUnavailableException("The tool gateway failed: " + e.getMessage(), e);
        }
    }
}
