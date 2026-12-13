package dev.asf.agentexecution.core.application.cancelruns;

import dev.asf.agentexecution.core.SandboxCleaner;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import dev.asf.execution.api.SandboxId;
import java.util.ArrayList;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class CancelRunsCommandHandler extends DomainCommandHandler<CancelRunsCommand> {

    private final RunRepository repository;
    private final SandboxCleaner cleaner;

    public CancelRunsCommandHandler(RunRepository repository, SandboxCleaner cleaner) {
        this.repository = repository;
        this.cleaner = cleaner;
    }

    @Override
    public DomainCommandResponse handle(CancelRunsCommand command) {
        var sandboxes = new ArrayList<SandboxId>();
        repository.updateUnfinished(command.workItemId(), run -> {
            if (run.cancel() && run.attempt() > 0) {
                sandboxes.add(new SandboxId(run.id(), run.attempt()));
            }
        });
        // After the transaction: removing a sandbox must not hold the locks.
        sandboxes.forEach(cleaner::destroy);
        return DomainCommandResponse.successResponse(command.workItemId());
    }
}
