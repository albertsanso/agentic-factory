package dev.asf.workmanagement.core.application.countworkitems;

import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import dev.asf.workmanagement.core.domain.port.WorkItemCounts;
import java.util.Map;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class CountWorkItemsQueryHandler extends DomainQueryHandler<CountWorkItemsQuery, Map<WorkItemStatus, Long>> {

    private final WorkItemCounts counts;

    public CountWorkItemsQueryHandler(WorkItemCounts counts) {
        this.counts = counts;
    }

    @Override
    public DomainQueryResponse<Map<WorkItemStatus, Long>> handle(CountWorkItemsQuery query) {
        return DomainQueryResponse.sucessResponse(counts.byStatus());
    }
}
