package dev.asf.agentexecution.core.application.requestrun;

import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Queues a run. Requesting the same run ID again has no effect. */
public class RequestRunCommand extends DomainCommand {

    private final RunId runId;
    private final RunTask task;
    private final UUID merge;

    public RequestRunCommand(RunId runId, RunTask task) {
        this(runId, task, null);
    }

    /** {@code merge} is the merge whose conflict the run resolves, or null. */
    public RequestRunCommand(RunId runId, RunTask task, UUID merge) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runId = runId;
        this.task = task;
        this.merge = merge;
    }

    public RunId runId() {
        return runId;
    }

    public UUID merge() {
        return merge;
    }

    public RunTask task() {
        return task;
    }
}
