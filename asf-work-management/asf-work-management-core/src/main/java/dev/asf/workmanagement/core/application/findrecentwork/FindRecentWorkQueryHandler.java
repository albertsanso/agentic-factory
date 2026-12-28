package dev.asf.workmanagement.core.application.findrecentwork;

import dev.asf.governance.api.WorkHistory;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.port.WorkFigures;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** When work ended is known to the audit journal, and which workflow it followed to work management. */
public class FindRecentWorkQueryHandler extends DomainQueryHandler<FindRecentWorkQuery, List<WorkItemId>> {

    private final WorkHistory history;
    private final WorkFigures work;

    public FindRecentWorkQueryHandler(WorkHistory history, WorkFigures work) {
        this.history = history;
        this.work = work;
    }

    @Override
    public DomainQueryResponse<List<WorkItemId>> handle(FindRecentWorkQuery query) {
        // Whatever the clock of the journal says by now.
        var ended = history.ended(query.since(), Instant.now().plus(Duration.ofDays(1))).stream()
                .map(WorkHistory.EndedWork::workItemId)
                .toList()
                .reversed();
        var following = work.following(query.workflow(), ended);
        return DomainQueryResponse.sucessResponse(
                ended.stream().filter(following::contains).distinct().limit(query.limit()).toList());
    }
}
