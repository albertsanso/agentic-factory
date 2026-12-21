package dev.asf.agentexecution.core.application.recordegress;

import dev.asf.agentexecution.core.domain.port.EgressRequestRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RecordEgressCommandHandler extends DomainCommandHandler<RecordEgressCommand> {

    private final EgressRequestRepository egressRequests;

    public RecordEgressCommandHandler(EgressRequestRepository egressRequests) {
        this.egressRequests = egressRequests;
    }

    @Override
    public DomainCommandResponse handle(RecordEgressCommand command) {
        if (!command.requests().isEmpty()) {
            egressRequests.insert(command.requests());
        }
        return DomainCommandResponse.successResponse(command.requests().size());
    }
}
