package dev.asf.agentexecution.core.application.finishrun;

import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.domain.model.RunChanges;
import dev.asf.agentexecution.core.domain.model.RunOutcome;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.execution.api.SandboxApi;
import dev.asf.execution.api.SandboxException;
import dev.asf.execution.api.SandboxException.Reason;
import dev.asf.execution.api.SandboxId;
import dev.asf.platform.kernel.RunId;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Takes the changes from the sandbox itself, so that what is stored is what the tools did, not what the
 * agent says it did. If the sandbox cannot be read, this throws and the run stays open: the worker
 * reports again, and when that does not help the lease expires and another attempt starts over.
 */
public class FinishRunCommandHandler extends DomainCommandHandler<FinishRunCommand> {

    private final RunRepository repository;
    private final SandboxApi sandboxes;
    private final SandboxCleaner cleaner;

    public FinishRunCommandHandler(RunRepository repository, SandboxApi sandboxes, SandboxCleaner cleaner) {
        this.repository = repository;
        this.sandboxes = sandboxes;
        this.cleaner = cleaner;
    }

    @Override
    public DomainCommandResponse handle(FinishRunCommand command) {
        finish(command.runId(), command.attempt(), command.outcome());
        return DomainCommandResponse.successResponse(command.runId());
    }

    private void finish(RunId runId, int attempt, RunOutcome outcome) {
        var held = repository.find(runId).filter(run -> run.isHeldBy(attempt));
        if (held.isEmpty()) {
            return;
        }
        if (!held.get().workspaceOpened()) {
            store(runId, attempt, outcome, null);
            return;
        }
        var sandbox = new SandboxId(runId, attempt);
        RunChanges changes = null;
        if (outcome instanceof RunOutcome.Succeeded) {
            try {
                changes = sandboxes
                        .changes(sandbox)
                        .map(c -> new RunChanges(c.baseCommit(), c.patch()))
                        .orElseThrow(() -> new SandboxException(
                                Reason.LOST, "The sandbox was lost before its changes were collected"));
            } catch (SandboxException e) {
                if (e.reason() != Reason.REJECTED) {
                    throw e;
                }
                outcome = new RunOutcome.Failed(e.getMessage());
            }
        }
        store(runId, attempt, outcome, changes);
        cleaner.destroy(sandbox);
    }

    /** The claim may have ended since it was checked; then the run ignores this. */
    private void store(RunId runId, int attempt, RunOutcome outcome, RunChanges changes) {
        repository.update(runId, run -> run.finish(attempt, outcome, changes));
    }
}
