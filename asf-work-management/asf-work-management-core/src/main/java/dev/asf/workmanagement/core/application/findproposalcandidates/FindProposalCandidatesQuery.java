package dev.asf.workmanagement.core.application.findproposalcandidates;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a list of {@code ProposalCandidate}: what the agent of this proposal was given; empty for any other ID. */
public class FindProposalCandidatesQuery extends DomainQuery {

    private final WorkItemId proposalId;

    public FindProposalCandidatesQuery(WorkItemId proposalId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.proposalId = proposalId;
    }

    public WorkItemId proposalId() {
        return proposalId;
    }
}
