package dev.asf.workmanagement.adapter.api;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.api.RecentWork;
import dev.asf.workmanagement.core.application.findrecentwork.FindRecentWorkQuery;
import java.time.Instant;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;

/** Serves {@link RecentWork} to other contexts in the same process. */
public class RecentWorkAdapter implements RecentWork {

    private final QueryBus queries;

    public RecentWorkAdapter(QueryBus queries) {
        this.queries = queries;
    }

    @Override
    public List<WorkItemId> ended(String workflow, Instant since, int limit) {
        DomainQueryResponse<List<WorkItemId>> response =
                queries.push(new FindRecentWorkQuery(workflow, since, limit));
        return response.getResponse();
    }
}
