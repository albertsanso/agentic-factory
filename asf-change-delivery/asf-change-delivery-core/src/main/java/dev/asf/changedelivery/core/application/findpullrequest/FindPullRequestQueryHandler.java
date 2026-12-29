package dev.asf.changedelivery.core.application.findpullrequest;

import dev.asf.changedelivery.core.BuildDetails;
import dev.asf.changedelivery.core.PullRequestDetails;
import dev.asf.changedelivery.core.domain.model.ChangeSet;
import dev.asf.changedelivery.core.domain.port.BuildFailureRepository;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import java.util.LinkedHashSet;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindPullRequestQueryHandler extends DomainQueryHandler<FindPullRequestQuery, PullRequestDetails> {

    private final ChangeSetRepository changeSets;
    private final DeliveryTargets targets;
    private final BuildFailureRepository failures;

    public FindPullRequestQueryHandler(
            ChangeSetRepository changeSets, DeliveryTargets targets, BuildFailureRepository failures) {
        this.changeSets = changeSets;
        this.targets = targets;
        this.failures = failures;
    }

    @Override
    public DomainQueryResponse<PullRequestDetails> handle(FindPullRequestQuery query) {
        return changeSets
                .find(query.workItemId())
                .map(changeSet -> PullRequestDetails.from(changeSet, builds(changeSet)))
                .map(DomainQueryResponse::sucessResponse)
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }

    /** The failed builds of the commits that the factory knows of this pull request. */
    private List<BuildDetails> builds(ChangeSet changeSet) {
        var target = targets.find(changeSet.repository()).orElse(null);
        if (target == null) {
            return List.of();
        }
        var commits = new LinkedHashSet<>(changeSet.follow().factoryCommits());
        if (changeSet.head() != null) {
            commits.add(changeSet.head());
        }
        return failures.findByCommits(target.github(), commits).stream().map(failure -> BuildDetails.from(failure, null)).toList();
    }
}
