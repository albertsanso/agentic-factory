package dev.asf.toolgateway.mcp;

import dev.asf.agentexecution.api.RunAccess;
import dev.asf.agentexecution.api.RunGrant;
import dev.asf.toolgateway.core.application.buildcontextpack.BuildContextPackCommand;
import dev.asf.toolgateway.core.application.calltool.CallToolCommand;
import dev.asf.toolgateway.core.application.findexternaldefinition.FindExternalDefinitionQuery;
import dev.asf.toolgateway.core.application.listtools.ListToolsQuery;
import dev.asf.toolgateway.core.application.mayusetool.MayUseToolQuery;
import dev.asf.toolgateway.core.domain.model.ToolDefinition;
import dev.asf.toolgateway.core.domain.model.ToolResult;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpStatelessSyncServer;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncPromptSpecification;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.server.transport.HttpServletStatelessServerTransport;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.GetPromptRequest;
import io.modelcontextprotocol.spec.McpSchema.GetPromptResult;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletConfig;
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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.BiFunction;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/**
 * Serves the tools over MCP, and the context pack of a run as a prompt, which is meant for the client and not for
 * the model: it is not among the tools and counts as no call. Stateless: every request carries the token of its run, so a run that loses its
 * lease loses its tools at once, and any instance can answer.
 */
public final class McpEndpoint {

    public static final String PATH = "/mcp";

    /** The prompt that answers with the context pack, and its argument: the instructions of the run. */
    public static final String CONTEXT_PACK = "context-pack";
    private static final String TASK = "task";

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
        var external = new ExternalTools(queries);
        DomainQueryResponse<List<ToolDefinition>> definitions = queries.push(new ListToolsQuery());
        var tools = definitions.getResponse().stream()
                .map(tool -> new SyncToolSpecification(
                        McpSchema.Tool.builder(tool.name(), tool.inputSchema())
                                .description(tool.description())
                                .build(),
                        (context, request) -> {
                            external.release();
                            return call(commands, context, request);
                        }))
                .toList();
        var server = McpServer.sync(transport)
                .serverInfo("asf-tool-gateway", "1")
                .capabilities(McpSchema.ServerCapabilities.builder().tools(false).prompts(false).build())
                .validateToolInputs(true)
                // On the thread of the request, which holds its trace.
                .immediateExecution(true)
                .tools(tools)
                .prompts(new SyncPromptSpecification(
                        McpSchema.Prompt.builder(CONTEXT_PACK)
                                .description("What the run should know about its repository")
                                .arguments(List.of(McpSchema.PromptArgument.builder(TASK)
                                        .description("The instructions of the run")
                                        .required(true)
                                        .build()))
                                .build(),
                        (context, request) -> {
                            external.release();
                            return contextPack(commands, context, request);
                        }))
                .addToolFilter((context, tool) -> mayUse(queries, grant(context), tool.name()))
                .requestTimeout(Duration.ofMinutes(15))
                .build();
        external.register(server, (context, request) -> {
            external.release();
            return call(commands, context, request);
        });
        return external.around(transport);
    }

    /**
     * The tools of external servers, which are not known when the gateway starts: each request registers those of the
     * grant of its run before the SDK looks them up. A tool that is exchanged is missing for a moment, so requests
     * hold a read lock until the SDK has found theirs, and an exchange holds the write lock.
     */
    private static final class ExternalTools {

        /** What an agent is never shown: the schema of a tool that is withheld, so that a call of it is answered. */
        private static final Map<String, Object> ANY_ARGUMENTS = Map.of("type", "object");

        private final QueryBus queries;
        /** The digest that each registered tool has, or an empty text for one without a definition. */
        private final Map<String, String> registered = new ConcurrentHashMap<>();
        private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock(true);
        private McpStatelessSyncServer server;
        private BiFunction<McpTransportContext, CallToolRequest, CallToolResult> handler;

        ExternalTools(QueryBus queries) {
            this.queries = queries;
        }

        void register(
                McpStatelessSyncServer server,
                BiFunction<McpTransportContext, CallToolRequest, CallToolResult> handler) {
            this.server = server;
            this.handler = handler;
        }

        HttpServlet around(HttpServlet transport) {
            return new HttpServlet() {
                @Override
                public void init(ServletConfig config) throws ServletException {
                    super.init(config);
                    transport.init(config);
                }

                @Override
                protected void service(HttpServletRequest request, HttpServletResponse response)
                        throws ServletException, IOException {
                    var grant = (RunGrant) request.getAttribute(GRANT);
                    if (grant != null) {
                        grant.externalTools().forEach(offer -> offer(offer.name(), offer.digest()));
                    }
                    lock.readLock().lock();
                    try {
                        transport.service(request, response);
                    } finally {
                        release();
                    }
                }

                @Override
                public void destroy() {
                    transport.destroy();
                }
            };
        }

        /** Once the SDK has found what a request asks for, it no longer holds up an exchange. */
        void release() {
            if (lock.getReadHoldCount() > 0) {
                lock.readLock().unlock();
            }
        }

        /**
         * Registers the definition that is offered. A tool that is withheld from this run is registered only if
         * nothing is: another run may still be offered what is there.
         */
        private void offer(String name, String digest) {
            var current = registered.get(name);
            if (current != null && (digest == null || digest.equals(current))) {
                return;
            }
            Optional<ToolDefinition> definition = digest == null ? Optional.empty() : definition(name, digest);
            lock.writeLock().lock();
            try {
                current = registered.get(name);
                if (current != null && (definition.isEmpty() || digest.equals(current))) {
                    return;
                }
                var tool = McpSchema.Tool.builder(
                                name, definition.map(ToolDefinition::inputSchema).orElse(ANY_ARGUMENTS))
                        .description(definition.map(ToolDefinition::description).orElse(""))
                        .build();
                if (current != null) {
                    server.removeTool(name);
                }
                server.addTool(new SyncToolSpecification(tool, handler));
                registered.put(name, definition.isPresent() ? digest : "");
            } finally {
                lock.writeLock().unlock();
            }
        }

        private Optional<ToolDefinition> definition(String name, String digest) {
            DomainQueryResponse<ToolDefinition> response =
                    queries.push(new FindExternalDefinitionQuery(name, digest));
            return response.isSuccess() ? Optional.of(response.getResponse()) : Optional.empty();
        }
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

    /** No messages if the run gets no pack. */
    private static GetPromptResult contextPack(
            CommandBus commands, McpTransportContext context, GetPromptRequest request) {
        var task = request.arguments() != null && request.arguments().get(TASK) instanceof String text ? text : "";
        var response = commands.push(new BuildContextPackCommand(grant(context), task));
        if (!response.isSuccess()) {
            throw new IllegalStateException(String.valueOf(response.getResponse()));
        }
        var pack = (String) response.getResponse();
        var messages = pack.isEmpty()
                ? List.<McpSchema.PromptMessage>of()
                : List.of(new McpSchema.PromptMessage(
                        McpSchema.Role.USER, McpSchema.TextContent.builder(pack).build()));
        return GetPromptResult.builder(messages).build();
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
