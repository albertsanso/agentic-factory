package dev.asf.agentexecution.core.application.mergenexttask;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Does the merge that is due for longest. Fails if none is due. */
public class MergeNextTaskCommand extends DomainCommand {

    public MergeNextTaskCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
