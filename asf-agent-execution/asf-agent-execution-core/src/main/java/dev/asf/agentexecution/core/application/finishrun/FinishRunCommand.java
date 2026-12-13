package dev.asf.agentexecution.core.application.finishrun;

import dev.asf.agentexecution.core.domain.model.RunOutcome;
import dev.asf.platform.kernel.RunId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Ends a run. Has no effect, and still succeeds, if the claim has ended. */
public class FinishRunCommand extends DomainCommand {

    private final RunId runId;
    private final int attempt;
    private final RunOutcome outcome;

    public FinishRunCommand(RunId runId, int attempt, RunOutcome outcome) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runId = runId;
        this.attempt = attempt;
        this.outcome = outcome;
    }

    public RunId runId() {
        return runId;
    }

    public int attempt() {
        return attempt;
    }

    public RunOutcome outcome() {
        return outcome;
    }
}
