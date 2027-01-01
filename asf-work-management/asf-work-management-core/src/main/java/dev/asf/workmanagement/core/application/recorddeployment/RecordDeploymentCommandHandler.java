package dev.asf.workmanagement.core.application.recorddeployment;

import dev.asf.workmanagement.core.domain.port.ProductionRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** Stored with the work items, so that a backlog needs no lookup in another context. */
public class RecordDeploymentCommandHandler extends DomainCommandHandler<RecordDeploymentCommand> {

    private final ProductionRepository production;

    public RecordDeploymentCommandHandler(ProductionRepository production) {
        this.production = production;
    }

    @Override
    public DomainCommandResponse handle(RecordDeploymentCommand command) {
        production.record(command.workItems(), command.version(), command.deployedAt());
        return DomainCommandResponse.successResponse(command.workItems());
    }
}
