package dev.asf.changedelivery.core.application.findreleasesignoff;

import dev.asf.changedelivery.core.ReleaseDeciders;
import dev.asf.changedelivery.core.ReleaseWaiting;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseState;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.projectworkflow.api.Projects;
import java.util.List;
import java.util.stream.Collectors;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindReleaseSignOffQueryHandler extends DomainQueryHandler<FindReleaseSignOffQuery, ReleaseWaiting> {

    private final ReleaseRepository releases;
    private final Projects projects;

    public FindReleaseSignOffQueryHandler(ReleaseRepository releases, Projects projects) {
        this.releases = releases;
        this.projects = projects;
    }

    @Override
    public DomainQueryResponse<ReleaseWaiting> handle(FindReleaseSignOffQuery query) {
        return releases.find(query.project(), query.number())
                .map(release -> DomainQueryResponse.sucessResponse(waiting(release, query.users())))
                .orElseGet(() -> DomainQueryResponse.failResponse(null));
    }

    private ReleaseWaiting waiting(Release release, List<String> users) {
        var waiting = release.state() == ReleaseState.IN_SIGN_OFF;
        var submission = waiting ? release.submission().orElseThrow() : null;
        return new ReleaseWaiting(
                release.version(),
                waiting,
                waiting && submission.needsSignature(),
                waiting ? submission.submittedAt() : null,
                users.stream()
                        .filter(user -> !ReleaseDeciders.roles(release, user, projects).isEmpty())
                        .collect(Collectors.toSet()));
    }
}
