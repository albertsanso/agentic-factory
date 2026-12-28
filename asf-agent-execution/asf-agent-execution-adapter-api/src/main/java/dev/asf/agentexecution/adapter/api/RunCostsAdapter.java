package dev.asf.agentexecution.adapter.api;

import dev.asf.agentexecution.api.RunCosts;
import dev.asf.agentexecution.core.RunCostReport;
import dev.asf.agentexecution.core.application.findrolecosts.FindRoleCostsQuery;
import dev.asf.agentexecution.core.application.findruncost.FindRunCostQuery;
import dev.asf.agentexecution.core.application.findworkitemcost.FindWorkItemCostQuery;
import dev.asf.agentexecution.core.application.findworkitemcosts.FindWorkItemCostsQuery;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link RunCosts} to other contexts in the same process. */
public class RunCostsAdapter implements RunCosts {

    private final QueryBus queries;

    public RunCostsAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Optional<RunCost> ofRun(RunId id) {
        DomainQueryResponse<RunCostReport> response = queries.push(new FindRunCostQuery(id));
        if (!response.isSuccess()) {
            return Optional.empty();
        }
        var report = response.getResponse();
        return Optional.of(new RunCost(
                report.workItemId(), cost(report.run()), cost(report.workItem()), report.repeats()));
    }

    @Override
    public Cost ofWorkItem(WorkItemId id) {
        DomainQueryResponse<dev.asf.agentexecution.core.domain.model.Cost> response =
                queries.push(new FindWorkItemCostQuery(id));
        return cost(response.getResponse());
    }

    @Override
    public Map<WorkItemId, Cost> ofWorkItems(Collection<WorkItemId> ids) {
        DomainQueryResponse<Map<WorkItemId, dev.asf.agentexecution.core.domain.model.Cost>> response =
                queries.push(new FindWorkItemCostsQuery(ids));
        return response.getResponse().entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> cost(entry.getValue())));
    }

    @Override
    public Map<WorkItemId, Map<String, Cost>> byRole(Collection<WorkItemId> ids) {
        DomainQueryResponse<Map<WorkItemId, Map<String, dev.asf.agentexecution.core.domain.model.Cost>>> response =
                queries.push(new FindRoleCostsQuery(ids));
        return response.getResponse().entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> entry.getValue().entrySet().stream()
                        .collect(Collectors.toMap(Map.Entry::getKey, role -> cost(role.getValue())))));
    }

    private static Cost cost(dev.asf.agentexecution.core.domain.model.Cost cost) {
        return new Cost(cost.usd(), cost.complete());
    }
}
