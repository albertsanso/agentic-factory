package dev.asf.preview.core.application.entervisit;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Trades a ticket for the value of the cookie; without success if the ticket opens nothing. */
public class EnterVisitCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String ticket;

    public EnterVisitCommand(WorkItemId workItemId, String ticket) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.ticket = ticket;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String ticket() {
        return ticket;
    }
}
