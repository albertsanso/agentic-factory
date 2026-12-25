package dev.asf.agentexecution.core.application.markroundsused;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The rework rounds of a work item are used up, and these roles took part in them. Repeating it changes nothing. */
public class MarkRoundsUsedCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final List<String> roles;

    public MarkRoundsUsedCommand(WorkItemId workItemId, List<String> roles) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.roles = List.copyOf(roles);
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public List<String> roles() {
        return roles;
    }
}
