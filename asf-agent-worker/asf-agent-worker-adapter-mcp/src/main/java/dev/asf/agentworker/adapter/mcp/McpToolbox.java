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
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/** Connects to the tool gateway as a plain MCP client, with the token of the run. */
public class McpToolbox implements Toolbox {

    private final URI gateway;
    private final Duration timeout;

    public McpToolbox(URI gateway, Duration timeout) {
        this.gateway = gateway;
        this.timeout = timeout;
    }

    @Override
    public Session open(ClaimedRun run) {
        var transport = HttpClientStreamableHttpTransport.builder(gateway.toString())
                .connectTimeout(Duration.ofSeconds(5))
                .httpRequestCustomizer((request, _, _, _, _) -> request.setHeader("Authorization", "Bearer " + run.token()))
                .build();
        var client = McpClient.sync(transport)
                .clientInfo(new McpSchema.Implementation("asf-agent-worker", "1"))
                .requestTimeout(timeout)
                .build();
        try {
            guard(client::initialize);
            var tools = guard(client::listTools).tools().stream()
                    .map(tool -> new ToolSpec(tool.name(), tool.description(), tool.inputSchema()))
                    .toList();
            return new McpSession(client, tools);
        } catch (RuntimeException e) {
            client.close();
            throw e;
        }
    }

    private record McpSession(McpSyncClient client, List<ToolSpec> tools) implements Session {

        @Override
        public ToolOutput call(ToolCall call) {
            // For MCP this is a protocol error, which would look as if the gateway had failed.
            if (tools.stream().noneMatch(tool -> tool.name().equals(call.name()))) {
                return new ToolOutput(call.id(), "There is no tool named '%s'".formatted(call.name()), true);
            }
            var result = guard(() -> client.callTool(CallToolRequest.builder(call.name())
                    .arguments(call.arguments())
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
