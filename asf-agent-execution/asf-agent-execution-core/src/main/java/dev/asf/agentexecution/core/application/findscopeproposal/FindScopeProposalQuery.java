package dev.asf.agentexecution.core.application.findscopeproposal;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with an {@code Optional} of the {@code ScopeProposalDetails} that were stored under this ID. */
public class FindScopeProposalQuery extends DomainQuery {

    private final WorkItemId proposalId;

    public FindScopeProposalQuery(WorkItemId proposalId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.proposalId = proposalId;
    }

    public WorkItemId proposalId() {
        return proposalId;
    }
}
