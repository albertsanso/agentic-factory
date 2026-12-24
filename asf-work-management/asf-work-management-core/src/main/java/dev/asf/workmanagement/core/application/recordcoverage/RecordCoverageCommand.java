package dev.asf.workmanagement.core.application.recordcoverage;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Keeps what covers the criteria of the requirement that the finished work item {@code workItemId} implements. Repeating it changes nothing. */
public class RecordCoverageCommand extends DomainCommand {

    private final WorkItemId workItemId;

    public RecordCoverageCommand(WorkItemId workItemId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }
}
