package dev.asf.quality.core.application.findverifications;

import dev.asf.quality.core.VerificationDetails;
import dev.asf.quality.core.VerificationHistory;
import dev.asf.workmanagement.api.WorkItemApi;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindVerificationsQueryHandler
        extends DomainQueryHandler<FindVerificationsQuery, List<VerificationDetails>> {

    private final VerificationHistory history;
    private final WorkItemApi workItems;

    public FindVerificationsQueryHandler(VerificationHistory history, WorkItemApi workItems) {
        this.history = history;
        this.workItems = workItems;
    }

    @Override
    public DomainQueryResponse<List<VerificationDetails>> handle(FindVerificationsQuery query) {
        if (workItems.find(query.workItemId()).isEmpty()) {
            return DomainQueryResponse.failResponse(null);
        }
        return DomainQueryResponse.sucessResponse(history.of(query.workItemId()));
    }
}
