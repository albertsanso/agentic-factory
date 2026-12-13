package dev.asf.agentworker.core.application.workonce;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Performs the next run, if there is one. Answers with whether there was; fails if the thread is interrupted. */
public class WorkOnceCommand extends DomainCommand {

    public WorkOnceCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
