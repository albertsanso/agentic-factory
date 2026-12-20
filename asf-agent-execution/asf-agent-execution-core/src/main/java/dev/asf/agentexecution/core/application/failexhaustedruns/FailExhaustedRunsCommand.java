package dev.asf.agentexecution.core.application.failexhaustedruns;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Fails every run whose last allowed attempt has lost its lease, and removes the sandbox of that attempt.
 * Repeating it has no effect.
 */
public class FailExhaustedRunsCommand extends DomainCommand {

    public FailExhaustedRunsCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
