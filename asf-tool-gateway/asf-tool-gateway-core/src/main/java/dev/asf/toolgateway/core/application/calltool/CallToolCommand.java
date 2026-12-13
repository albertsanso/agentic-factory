package dev.asf.toolgateway.core.application.calltool;

import dev.asf.agentexecution.api.RunGrant;
import dev.asf.toolgateway.core.domain.model.ToolResult;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Answers with {@link ToolResult}, also when the role may not use the tool. */
public class CallToolCommand extends DomainCommand {

    private final RunGrant grant;
    private final String tool;
    private final Map<String, Object> arguments;

    public CallToolCommand(RunGrant grant, String tool, Map<String, Object> arguments) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.grant = grant;
        this.tool = tool;
        this.arguments = arguments;
    }

    public RunGrant grant() {
        return grant;
    }

    public String tool() {
        return tool;
    }

    public Map<String, Object> arguments() {
        return arguments;
    }
}
