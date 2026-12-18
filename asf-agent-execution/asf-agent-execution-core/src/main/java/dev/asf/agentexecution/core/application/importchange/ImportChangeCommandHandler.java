package dev.asf.agentexecution.core.application.importchange;

import dev.asf.agentexecution.core.RunArtifacts;
import dev.asf.agentexecution.core.domain.port.RunRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Keeps the change as a change set, produced by delivery, and still in the table of imported changes. */
public class ImportChangeCommandHandler extends DomainCommandHandler<ImportChangeCommand> {

    private final RunRepository repository;
    private final RunArtifacts artifacts;

    public ImportChangeCommandHandler(RunRepository repository, RunArtifacts artifacts) {
        this.repository = repository;
        this.artifacts = artifacts;
    }

    @Override
    public DomainCommandResponse handle(ImportChangeCommand command) {
        repository.importChange(command.workItemId(), command.importId(), command.changes());
        artifacts.storeImportedChanges(command.workItemId(), command.importId(), command.changes());
        return DomainCommandResponse.successResponse(command.importId());
    }
}
