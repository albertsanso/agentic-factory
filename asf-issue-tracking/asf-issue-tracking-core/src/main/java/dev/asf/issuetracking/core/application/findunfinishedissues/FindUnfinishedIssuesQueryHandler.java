package dev.asf.issuetracking.core.application.findunfinishedissues;

import dev.asf.issuetracking.core.UnfinishedIssue;
import dev.asf.issuetracking.core.domain.port.TrackedIssueRepository;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindUnfinishedIssuesQueryHandler
        extends DomainQueryHandler<FindUnfinishedIssuesQuery, List<UnfinishedIssue>> {

    private final TrackedIssueRepository issues;

    public FindUnfinishedIssuesQueryHandler(TrackedIssueRepository issues) {
        this.issues = issues;
    }

    @Override
    public DomainQueryResponse<List<UnfinishedIssue>> handle(FindUnfinishedIssuesQuery query) {
        return DomainQueryResponse.sucessResponse(issues.findUnfinished().stream()
                .map(issue -> new UnfinishedIssue(issue.repository(), issue.label()))
                .toList());
    }
}
