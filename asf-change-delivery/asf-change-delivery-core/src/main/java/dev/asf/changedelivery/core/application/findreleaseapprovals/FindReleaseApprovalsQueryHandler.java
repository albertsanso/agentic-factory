package dev.asf.changedelivery.core.application.findreleaseapprovals;

import dev.asf.changedelivery.core.ReleaseApproval;
import dev.asf.changedelivery.core.ReleaseDeciders;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.projectworkflow.api.Projects;
import java.util.List;
import java.util.stream.Stream;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindReleaseApprovalsQueryHandler
        extends DomainQueryHandler<FindReleaseApprovalsQuery, List<ReleaseApproval>> {

    private final ReleaseRepository releases;
    private final Projects projects;

    public FindReleaseApprovalsQueryHandler(ReleaseRepository releases, Projects projects) {
        this.releases = releases;
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<List<ReleaseApproval>> handle(FindReleaseApprovalsQuery query) {
        return DomainQueryResponse.sucessResponse(releases.inSignOff().stream()
                .flatMap(release -> approval(release, query.user()))
                .toList());
    }

    private Stream<ReleaseApproval> approval(Release release, String user) {
        var roles = ReleaseDeciders.roles(release, user, projects);
        if (roles.isEmpty()) {
            return Stream.empty();
        }
        var submission = release.submission().orElseThrow();
        return Stream.of(new ReleaseApproval(
                release.project(), release.number(), release.version(), roles, submission.digest(),
                submission.needsSignature(), submission.submittedBy(), submission.submittedAt()));
    }
}
