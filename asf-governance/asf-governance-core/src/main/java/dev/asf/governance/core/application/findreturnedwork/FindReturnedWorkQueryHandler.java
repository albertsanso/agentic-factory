package dev.asf.governance.core.application.findreturnedwork;

import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Set;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindReturnedWorkQueryHandler extends DomainQueryHandler<FindReturnedWorkQuery, Set<WorkItemId>> {

    private final GateRepository gates;

    public FindReturnedWorkQueryHandler(GateRepository gates) {
        this.gates = gates;
    }

    @Override
    public DomainQueryResponse<Set<WorkItemId>> handle(FindReturnedWorkQuery query) {
        return DomainQueryResponse.sucessResponse(
                query.workItemIds().isEmpty() ? Set.of() : gates.withChangesRequested(query.workItemIds()));
    }
}
