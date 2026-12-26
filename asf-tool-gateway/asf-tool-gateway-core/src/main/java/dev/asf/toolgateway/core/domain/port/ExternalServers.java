package dev.asf.toolgateway.core.domain.port;

import dev.asf.toolgateway.core.ExternalServerException;
import dev.asf.toolgateway.core.domain.model.ExternalDefinition;
import dev.asf.toolgateway.core.domain.model.ToolResult;
import java.util.List;
import java.util.Map;

/** The external MCP servers. Nothing that comes back from here holds a credential. */
public interface ExternalServers {

    /** All tools that the server lists now. */
    List<ExternalDefinition> list(String server) throws ExternalServerException;

    /**
     * Sends the name and the arguments and nothing else. Never throws: a failure is an error for the agent that
     * names the server.
     */
    ToolResult call(String server, String tool, Map<String, Object> arguments);
}
