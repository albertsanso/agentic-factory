package dev.asf.agentexecution.core.application.removesandboxes;

import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.domain.port.SandboxRemovalRepository;
import dev.asf.execution.api.SandboxId;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Takes one due removal at a time until none is due. It stops at the first failure, so that an execution process
 * that is down costs one wait and not one for each row; a taken row is due again after 30 seconds by itself.
 */
public class RemoveSandboxesCommandHandler extends DomainCommandHandler<RemoveSandboxesCommand> {

    private final SandboxRemovalRepository removals;
    private final SandboxCleaner cleaner;

    public RemoveSandboxesCommandHandler(SandboxRemovalRepository removals, SandboxCleaner cleaner) {
        this.removals = removals;
        this.cleaner = cleaner;
    }

    @Override
    public DomainCommandResponse handle(RemoveSandboxesCommand command) {
        int removed = 0;
        for (var next = removals.takeDue(); next.isPresent(); next = removals.takeDue()) {
            if (!cleaner.destroy(new SandboxId(next.get().runId(), next.get().attempt()))) {
                break;
            }
            removed++;
        }
        return DomainCommandResponse.successResponse(removed);
    }
}
