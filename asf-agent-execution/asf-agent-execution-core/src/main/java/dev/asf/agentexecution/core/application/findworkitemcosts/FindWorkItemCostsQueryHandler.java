package dev.asf.agentexecution.core.application.findworkitemcosts;

import dev.asf.agentexecution.core.domain.model.Cost;
import dev.asf.agentexecution.core.domain.port.ModelCallRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Map;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindWorkItemCostsQueryHandler
        extends DomainQueryHandler<FindWorkItemCostsQuery, Map<WorkItemId, Cost>> {

    private final ModelCallRepository calls;

    public FindWorkItemCostsQueryHandler(ModelCallRepository calls) {
        this.calls = calls;
    }

    @Override
    public DomainQueryResponse<Map<WorkItemId, Cost>> handle(FindWorkItemCostsQuery query) {
        return DomainQueryResponse.sucessResponse(
                query.workItemIds().isEmpty() ? Map.of() : calls.costOfWorkItems(query.workItemIds()));
    }
}
