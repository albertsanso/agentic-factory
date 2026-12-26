package dev.asf.agentexecution.core.application.observetoolserver;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * What one look at a server showed. It fails, with a message, for a server or a tool that is not configured, and then
 * changes nothing. With a {@code problem} only that is noted.
 */
public class ObserveToolServerCommand extends DomainCommand {

    public record SeenTool(
            String name, String description, Map<String, Object> inputSchema, Boolean readOnlyHint) {}

    private final String server;
    private final List<SeenTool> tools;
    private final String problem;

    public ObserveToolServerCommand(String server, List<SeenTool> tools, String problem) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.server = server;
        this.tools = List.copyOf(tools);
        this.problem = problem;
    }

    public String server() {
        return server;
    }

    public List<SeenTool> tools() {
        return tools;
    }

    public String problem() {
        return problem;
    }
}
