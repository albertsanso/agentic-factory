package dev.asf.agentexecution.core.application.requestproposal;

import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Queues the run of a proposal for the scope of an iteration, with the released version of the agent role. Answers with the {@code RunId}, or fails with a message. */
public class RequestProposalCommand extends DomainCommand {

    private final RunId runId;
    private final RunTask task;

    public RequestProposalCommand(RunId runId, RunTask task) {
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
