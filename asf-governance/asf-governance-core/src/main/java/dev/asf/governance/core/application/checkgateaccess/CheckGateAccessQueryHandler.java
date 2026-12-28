package dev.asf.governance.core.application.checkgateaccess;

import dev.asf.governance.core.domain.port.GateRepository;
import dev.asf.projectworkflow.api.Projects;
import dev.asf.workmanagement.api.WorkItemApi;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class CheckGateAccessQueryHandler extends DomainQueryHandler<CheckGateAccessQuery, Boolean> {

    private final GateRepository gates;
    private final WorkItemApi workItems;
    private final Projects projects;

    public CheckGateAccessQueryHandler(GateRepository gates, WorkItemApi workItems, Projects projects) {
        this.gates = gates;
        this.workItems = workItems;
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<Boolean> handle(CheckGateAccessQuery query) {
        var allowed = gates.find(query.gateId())
                .flatMap(gate -> workItems.find(gate.workItemId()))
                .map(workItem -> projects.accessOf(query.user()).allows(workItem.project()))
                .orElse(false);
        return DomainQueryResponse.sucessResponse(allowed);
    }
}
