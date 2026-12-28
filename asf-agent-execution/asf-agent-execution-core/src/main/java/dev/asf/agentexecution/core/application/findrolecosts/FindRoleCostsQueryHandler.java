package dev.asf.agentexecution.core.application.findrolecosts;

import dev.asf.agentexecution.core.domain.model.Cost;
import dev.asf.agentexecution.core.domain.port.ModelCallRepository;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Map;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindRoleCostsQueryHandler
        extends DomainQueryHandler<FindRoleCostsQuery, Map<WorkItemId, Map<String, Cost>>> {

    private final ModelCallRepository calls;

    public FindRoleCostsQueryHandler(ModelCallRepository calls) {
        this.calls = calls;
    }

    @Override
    public DomainQueryResponse<Map<WorkItemId, Map<String, Cost>>> handle(FindRoleCostsQuery query) {
        return DomainQueryResponse.sucessResponse(
                query.workItemIds().isEmpty() ? Map.of() : calls.costByRole(query.workItemIds()));
    }
}
