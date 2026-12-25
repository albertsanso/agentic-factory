package dev.asf.agentexecution.core.application.judgecanaries;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Ends the running canaries that exceed one of their limits, and notes which others have enough work items. */
public class JudgeCanariesCommand extends DomainCommand {

    public JudgeCanariesCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
