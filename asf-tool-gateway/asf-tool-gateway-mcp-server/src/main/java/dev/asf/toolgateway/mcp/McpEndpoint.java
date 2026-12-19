package dev.asf.toolgateway.mcp;

import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.toolgateway.core.application.calltool.CallToolCommand;
import dev.asf.toolgateway.core.application.listtools.ListToolsQuery;
import dev.asf.toolgateway.core.application.mayusetool.MayUseToolQuery;
import dev.asf.toolgateway.core.domain.model.ToolDefinition;
import dev.asf.toolgateway.core.domain.model.ToolResult;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.server.transport.HttpServletStatelessServerTransport;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/**
 * Serves the tools over MCP. Stateless: every request carries the token of its run, so a run that loses its
 * lease loses its tools at once, and any instance can answer.
 */
public final class McpEndpoint {

    public static final String PATH = "/mcp";

    /** Where a request carries the ID that the model gave the call, by which a repeat of it is known. */
    private static final String CALL_ID = "asf/call-id";

    private static final String GRANT = RunGrant.class.getName();
    private static final String BEARER = "Bearer ";

    private McpEndpoint() {}

    public static HttpServlet servlet(CommandBus commands, QueryBus queries) {
        var transport = HttpServletStatelessServerTransport.builder()
                .messageEndpoint(PATH)
                .contextExtractor(request -> McpTransportContext.create(Map.of(GRANT, request.getAttribute(GRANT))))
                .build();
        DomainQueryResponse<List<ToolDefinition>> definitions = queries.push(new ListToolsQuery());
        var tools = definitions.getResponse().stream()
                .map(tool -> new SyncToolSpecification(
                        McpSchema.Tool.builder(tool.name(), tool.inputSchema())
                                .description(tool.description())
                                .build(),
                        (context, request) -> call(commands, context, request)))
                .toList();
        McpServer.sync(transport)
                .serverInfo("asf-tool-gateway", "1")
                .capabilities(McpSchema.ServerCapabilities.builder().tools(false).build())
                .validateToolInputs(true)
                // On the thread of the request, which holds its trace.
                .immediateExecution(true)
                .tools(tools)
                .addToolFilter((context, tool) -> mayUse(queries, grant(context), tool.name()))
                .requestTimeout(Duration.ofMinutes(15))
                .build();
        return transport;
    }

    private static boolean mayUse(QueryBus queries, RunGrant grant, String tool) {
        DomainQueryResponse<Boolean> response = queries.push(new MayUseToolQuery(grant, tool));
        return response.isSuccess() && response.getResponse();
    }

    private static CallToolResult call(CommandBus commands, McpTransportContext context, CallToolRequest request) {
        var arguments = request.arguments() == null ? Map.<String, Object>of() : request.arguments();
        var callId = request.meta() != null && request.meta().get(CALL_ID) instanceof String id ? id : null;
        var response = commands.push(new CallToolCommand(grant(context), request.name(), arguments, callId));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
        var result = (ToolResult) response.getResponse();
        return CallToolResult.builder()
                .addTextContent(result.text())
                .isError(result.error())
                .build();
    }

    private static RunGrant grant(McpTransportContext context) {
        return (RunGrant) context.get(GRANT);
    }

    /** Turns away requests without the token of a running attempt. */
    public static Filter authentication(RunAccess runs) {
        return new HttpFilter() {
            @Override
            protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                    throws IOException, ServletException {
                var header = request.getHeader("Authorization");
                var grant = header != null && header.startsWith(BEARER)
                        ? runs.find(header.substring(BEARER.length()))
                        : Optional.<RunGrant>empty();
                if (grant.isEmpty()) {
                    response.setHeader("WWW-Authenticate", "Bearer");
                    response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
                    return;
                }
                request.setAttribute(GRANT, grant.get());
                chain.doFilter(request, response);
            }
        };
    }
}
