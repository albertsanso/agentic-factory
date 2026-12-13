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

    public RequestRunCommand(RunId runId, RunTask task) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runId = runId;
        this.task = task;
    }

    public RunId runId() {
        return runId;
    }

    public RunTask task() {
        return task;
    }
}
