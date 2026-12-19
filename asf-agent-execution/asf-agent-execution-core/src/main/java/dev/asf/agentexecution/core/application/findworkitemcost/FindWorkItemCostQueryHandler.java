package dev.asf.agentexecution.core.application.findworkitemcost;

import dev.asf.agentexecution.core.domain.model.Cost;
import dev.asf.agentexecution.core.domain.port.ModelCallRepository;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindWorkItemCostQueryHandler extends DomainQueryHandler<FindWorkItemCostQuery, Cost> {

    private final ModelCallRepository calls;

    public FindWorkItemCostQueryHandler(ModelCallRepository calls) {
        this.calls = calls;
    }

    @Override
    public DomainQueryResponse<Cost> handle(FindWorkItemCostQuery query) {
        return DomainQueryResponse.sucessResponse(calls.costOfWorkItem(query.workItemId()));
    }
}
