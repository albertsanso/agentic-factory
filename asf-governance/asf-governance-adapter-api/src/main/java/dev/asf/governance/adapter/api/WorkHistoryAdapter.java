package dev.asf.governance.adapter.api;

import dev.asf.governance.api.WorkHistory;
import dev.asf.governance.core.WorkEnd;
import dev.asf.governance.core.application.findendedwork.FindEndedWorkQuery;
import dev.asf.governance.core.application.findlastblocked.FindLastBlockedQuery;
import dev.asf.governance.core.application.findreworkrounds.FindReworkRoundsQuery;
import dev.asf.governance.core.application.findworkends.FindWorkEndsQuery;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link WorkHistory} to other contexts in the same process. */
public class WorkHistoryAdapter implements WorkHistory {

    private final QueryBus queries;

    public WorkHistoryAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public List<EndedWork> ended(Instant from, Instant until) {
        DomainQueryResponse<List<WorkEnd>> response = queries.push(new FindEndedWorkQuery(from, until));
        return translated(response.getResponse());
    }

    @Override
    public List<EndedWork> ended(Collection<WorkItemId> workItemIds) {
        DomainQueryResponse<List<WorkEnd>> response = queries.push(new FindWorkEndsQuery(workItemIds));
        return translated(response.getResponse());
    }

    private static List<EndedWork> translated(List<WorkEnd> ends) {
        return ends.stream()
                .map(end -> new EndedWork(end.workItemId(), end.at(), end.done()))
                .toList();
    }

    @Override
    public Map<WorkItemId, Integer> reworkRounds(Collection<WorkItemId> workItemIds) {
        DomainQueryResponse<Map<WorkItemId, Integer>> response =
                queries.push(new FindReworkRoundsQuery(workItemIds));
        return response.getResponse();
    }

    @Override
    public Map<WorkItemId, Instant> lastBlocked(Collection<WorkItemId> workItemIds) {
        DomainQueryResponse<Map<WorkItemId, Instant>> response = queries.push(new FindLastBlockedQuery(workItemIds));
        return response.getResponse();
    }
}
