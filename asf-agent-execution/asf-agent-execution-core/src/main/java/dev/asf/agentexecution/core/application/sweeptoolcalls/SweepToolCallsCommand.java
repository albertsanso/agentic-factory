package dev.asf.agentexecution.core.application.sweeptoolcalls;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Tidies the tool calls of attempts that have ended: records those without an outcome as unknown, and removes
 * results that are left over.
 */
public class SweepToolCallsCommand extends DomainCommand {

    public SweepToolCallsCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
