package dev.asf.operations.adapter.api;

import dev.asf.operations.api.IncidentAnalyses;
import dev.asf.operations.core.IncidentDetails;
import dev.asf.operations.core.application.findincidentbrief.FindIncidentBriefQuery;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

public class IncidentAnalysesAdapter implements IncidentAnalyses {

    private final QueryBus queries;

    public IncidentAnalysesAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Optional<Brief> brief(WorkItemId workItemId) {
        DomainQueryResponse<IncidentDetails> response = queries.push(new FindIncidentBriefQuery(workItemId.value()));
        if (!response.isSuccess()) {
            throw new IllegalStateException("The incident of work item " + workItemId.value() + " cannot be read");
        }
        return Optional.ofNullable(response.getResponse()).map(found -> new Brief(
                found.alerts().stream()
                        .map(a -> new Alert(a.labels(), a.annotations(), a.startsAt(), a.resolvedAt() != null))
                        .toList(),
                found.signals(),
                found.deployments().stream()
                        .map(d -> new Deployment(
                                d.commit(),
                                d.deployedAt(),
                                d.workItems().stream().map(WorkItemId::new).toList(),
                                d.commits().stream().map(c -> new Commit(c.sha(), c.subject())).toList()))
                        .toList()));
    }
}
