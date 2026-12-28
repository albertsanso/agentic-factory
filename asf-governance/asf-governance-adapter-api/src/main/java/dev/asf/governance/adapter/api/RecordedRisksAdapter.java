package dev.asf.governance.adapter.api;

import dev.asf.governance.api.RecordedRisks;
import dev.asf.governance.core.application.findrecordedrisks.FindRecordedRisksQuery;
import dev.asf.governance.core.domain.model.RiskAssessment;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Collection;
import java.util.Map;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link RecordedRisks} to other contexts in the same process. */
public class RecordedRisksAdapter implements RecordedRisks {

    private final QueryBus queries;

    public RecordedRisksAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public Map<WorkItemId, Recorded> of(Collection<WorkItemId> workItemIds) {
        DomainQueryResponse<Map<WorkItemId, RiskAssessment>> response =
                queries.push(new FindRecordedRisksQuery(workItemIds));
        return response.getResponse().entrySet().stream()
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        entry -> new Recorded(entry.getValue().tier(), entry.getValue().requiredRoles())));
    }
}
