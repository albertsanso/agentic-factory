package dev.asf.workmanagement.core.application.recordtaskoutcome;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.model.TaskOutcome;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Records what became of a run or a merge of a task. Answers with {@link dev.asf.workmanagement.core.TaskRequests}. */
public class RecordTaskOutcomeCommand extends DomainCommand {

    private final WorkItemId workItemId;
    private final String task;
    private final TaskOutcome outcome;

    public RecordTaskOutcomeCommand(WorkItemId workItemId, String task, TaskOutcome outcome) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemId = workItemId;
        this.task = task;
        this.outcome = outcome;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String task() {
        return task;
    }

    public TaskOutcome outcome() {
        return outcome;
    }
}
