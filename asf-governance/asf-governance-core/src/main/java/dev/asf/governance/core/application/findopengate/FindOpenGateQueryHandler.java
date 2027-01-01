package dev.asf.governance.core.application.findopengate;

import dev.asf.governance.core.OpenGate;
import dev.asf.governance.core.domain.model.GateStatus;
import dev.asf.governance.core.domain.port.GateRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindOpenGateQueryHandler extends DomainQueryHandler<FindOpenGateQuery, OpenGate> {

    private final GateRepository gates;

    public FindOpenGateQueryHandler(GateRepository gates) {
        this.gates = gates;
    }

    @Override
    public DomainQueryResponse<OpenGate> handle(FindOpenGateQuery query) {
        // Newest first: a work item has at most one that is open.
        return gates.findByWorkItem(query.workItemId()).stream()
                .filter(gate -> gate.status() == GateStatus.OPEN)
                .findFirst()
                .map(gate -> DomainQueryResponse.sucessResponse(new OpenGate(gate.id(), gate.subject(), gate.changeDigest())))
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
