package dev.asf.agentexecution.core.application.requestmerge;

import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Queues the merge of the changes that an ended run made for a task. Requesting the same merge again has no effect. */
public class RequestMergeCommand extends DomainCommand {

    private final UUID mergeId;
    private final WorkItemId workItemId;
    private final String stage;
    private final String task;
    private final RunId runId;
    private final String repository;

    public RequestMergeCommand(
            UUID mergeId, WorkItemId workItemId, String stage, String task, RunId runId, String repository) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.mergeId = mergeId;
        this.workItemId = workItemId;
        this.stage = stage;
        this.task = task;
        this.runId = runId;
        this.repository = repository;
    }

    public UUID mergeId() {
        return mergeId;
    }

    public WorkItemId workItemId() {
        return workItemId;
    }

    public String stage() {
        return stage;
    }

    public String task() {
        return task;
    }

    public RunId runId() {
        return runId;
    }

    public String repository() {
        return repository;
    }
}
