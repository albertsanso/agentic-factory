package dev.asf.agentexecution.core.application.deleteexpiredtranscripts;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Deletes the content of work items that ended longer ago than the retention. Usage and cost stay. */
public class DeleteExpiredTranscriptsCommand extends DomainCommand {

    public DeleteExpiredTranscriptsCommand() {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
    }
}
