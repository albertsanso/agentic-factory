package dev.asf.agentexecution.core.application.recordreviewedchange;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The change of a work item was reviewed after an automatic merge, with a {@code defect} or without one. */
public class RecordReviewedChangeCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final boolean defect;

    public RecordReviewedChangeCommand(WorkItemId workItemId, boolean defect) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.defect = defect;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public boolean defect() {
        return defect;
    }
}
