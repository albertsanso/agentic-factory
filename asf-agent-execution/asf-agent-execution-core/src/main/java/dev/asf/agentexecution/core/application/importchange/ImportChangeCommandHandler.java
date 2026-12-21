package dev.asf.agentexecution.core.application.importchange;

import dev.asf.agentexecution.core.RunArtifacts;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Keeps the change as a change set, produced by delivery. */
public class ImportChangeCommandHandler extends DomainCommandHandler<ImportChangeCommand> {

    private final RunArtifacts artifacts;

    public ImportChangeCommandHandler(RunArtifacts artifacts) {
        this.artifacts = artifacts;
    }

    @Override
    public DomainCommandResponse handle(ImportChangeCommand command) {
        artifacts.storeImportedChanges(command.workItemId(), command.importId(), command.changes());
        return DomainCommandResponse.successResponse(command.importId());
    }
}
