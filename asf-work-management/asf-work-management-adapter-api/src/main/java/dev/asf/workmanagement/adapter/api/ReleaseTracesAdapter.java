package dev.asf.workmanagement.adapter.api;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.ReleaseTraces;
import dev.asf.workmanagement.core.ReleaseTrace;
import dev.asf.workmanagement.core.application.findreleasetraces.FindReleaseTracesQuery;
import java.util.Collection;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link ReleaseTraces} to other contexts in the same process. */
public class ReleaseTracesAdapter implements ReleaseTraces {

    private final QueryBus queries;

    public ReleaseTracesAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public List<Trace> of(Collection<WorkItemId> workItemIds) {
        DomainQueryResponse<List<ReleaseTrace>> response = queries.push(new FindReleaseTracesQuery(workItemIds));
        return response.getResponse().stream().map(ReleaseTracesAdapter::view).toList();
    }

    private static Trace view(ReleaseTrace trace) {
        var requirement = trace.requirement();
        var iteration = trace.iteration();
        return new Trace(
                trace.workItemId(),
                trace.description(),
                trace.requester(),
                trace.urgentReason(),
                requirement == null
                        ? null
                        : new Requirement(
                                requirement.number(),
                                requirement.version(),
                                requirement.title(),
                                requirement.slice(),
                                requirement.criteria().stream()
                                        .map(criterion -> new Criterion(criterion.id(), criterion.text()))
                                        .toList()),
                iteration == null
                        ? null
                        : new Iteration(
                                iteration.number(),
                                iteration.scopeDecisions().stream()
                                        .map(decision -> new Decision(
                                                decision.role(), decision.person(), decision.approved(),
                                                decision.decidedAt(), decision.meaning()))
                                        .toList()));
    }
}
