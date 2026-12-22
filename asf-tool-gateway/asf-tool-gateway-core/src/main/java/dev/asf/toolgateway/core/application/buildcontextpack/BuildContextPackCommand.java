package dev.asf.toolgateway.core.application.buildcontextpack;

import dev.asf.agentexecution.api.RunGrant;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Builds the context pack of the run of the grant for its task, records it and answers with its text, which is
 * empty if the run gets none.
 */
public class BuildContextPackCommand extends DomainCommand {

    private final RunGrant grant;
    private final String task;

    public BuildContextPackCommand(RunGrant grant, String task) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.grant = grant;
        this.task = task;
    }

    public RunGrant grant() {
        return grant;
    }

    public String task() {
        return task;
    }
}
