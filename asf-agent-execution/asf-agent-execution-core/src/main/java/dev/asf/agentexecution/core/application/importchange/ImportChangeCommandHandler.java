package dev.asf.agentexecution.core.application.importchange;

import dev.asf.agentexecution.core.domain.port.RunRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class ImportChangeCommandHandler extends DomainCommandHandler<ImportChangeCommand> {

    private final RunRepository repository;

    public ImportChangeCommandHandler(RunRepository repository) {
        this.repository = repository;
    }

    @Override
    public DomainCommandResponse handle(ImportChangeCommand command) {
        repository.importChange(command.workItemId(), command.importId(), command.changes());
        return DomainCommandResponse.successResponse(command.importId());
    }
}
