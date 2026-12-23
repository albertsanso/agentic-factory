package dev.asf.agentexecution.core.application.requesttrial;

import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * Queues the run of a trial: the version asked for, whatever is released, from a commit. The task names the trial in
 * place of a work item. Requesting the same run ID again has no effect.
 */
public class RequestTrialCommand extends DomainCommand {

    private final RunId runId;
    private final RunTask task;
    private final String version;
    private final String baseCommit;

    public RequestTrialCommand(RunId runId, RunTask task, String version, String baseCommit) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runId = runId;
        this.task = task;
        this.version = version;
        this.baseCommit = baseCommit;
    }

    public RunId runId() {
        return runId;
    }

    public RunTask task() {
        return task;
    }

    public String version() {
        return version;
    }

    public String baseCommit() {
        return baseCommit;
    }
}
