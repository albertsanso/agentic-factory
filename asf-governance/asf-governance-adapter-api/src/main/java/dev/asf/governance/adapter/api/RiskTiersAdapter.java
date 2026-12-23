package dev.asf.governance.adapter.api;

import dev.asf.governance.api.RiskTiers;
import dev.asf.governance.core.application.findtiers.FindTiersQuery;
import dev.asf.platform.kernel.RiskTier;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.Map;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link RiskTiers} to other contexts in the same process. */
public class RiskTiersAdapter implements RiskTiers {

    private final QueryBus queries;

    public RiskTiersAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Map<WorkItemId, RiskTier> of(Collection<WorkItemId> workItemIds) {
        DomainQueryResponse<Map<WorkItemId, RiskTier>> response = queries.push(new FindTiersQuery(workItemIds));
        return response.getResponse();
    }
}
