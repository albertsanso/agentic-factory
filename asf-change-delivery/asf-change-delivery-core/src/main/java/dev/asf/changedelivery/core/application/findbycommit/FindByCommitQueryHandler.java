package dev.asf.changedelivery.core.application.findbycommit;

import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.platform.kernel.WorkItemId;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

/** Finds the work item of the merge commit of its pull request, or of a commit that the factory pushed for it. */
public class FindByCommitQueryHandler extends DomainQueryHandler<FindByCommitQuery, WorkItemId> {

    private final ChangeSetRepository changeSets;

    public FindByCommitQueryHandler(ChangeSetRepository changeSets) {
        this.changeSets = changeSets;
    }

    @Override
    public DomainQueryResponse<WorkItemId> handle(FindByCommitQuery query) {
        var commit = query.commit();
        if (commit == null || commit.isBlank()) {
            return DomainQueryResponse.failResponse(null);
        }
        return changeSets
                .findByCommit(commit.strip().toLowerCase(java.util.Locale.ROOT))
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }
}
