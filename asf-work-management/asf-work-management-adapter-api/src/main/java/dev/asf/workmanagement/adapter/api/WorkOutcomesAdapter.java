package dev.asf.workmanagement.adapter.api;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.WorkOutcomes;
import dev.asf.workmanagement.core.WorkResult;
import dev.asf.workmanagement.core.application.findworkoutcomes.FindWorkOutcomesQuery;
import java.util.Collection;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link WorkOutcomes} to other contexts in the same process. */
public class WorkOutcomesAdapter implements WorkOutcomes {

    private final QueryBus queries;

    public WorkOutcomesAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public List<WorkOutcome> of(Collection<WorkItemId> workItemIds) {
        DomainQueryResponse<List<WorkResult>> response = queries.push(new FindWorkOutcomesQuery(workItemIds));
        return response.getResponse().stream()
                .map(result -> new WorkOutcome(
                        result.workItemId(),
                        State.valueOf(result.state().name()),
                        result.endedAt(),
                        Acceptance.valueOf(result.judgement().name()),
                        result.reworkRounds()))
                .toList();
    }
}
