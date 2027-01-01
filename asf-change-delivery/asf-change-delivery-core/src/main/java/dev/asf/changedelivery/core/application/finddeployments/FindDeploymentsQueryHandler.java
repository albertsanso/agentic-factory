package dev.asf.changedelivery.core.application.finddeployments;

import dev.asf.changedelivery.core.DeliveryTarget;
import dev.asf.changedelivery.core.Deployments;
import dev.asf.changedelivery.core.ReleaseDeployments;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseSubmission;
import dev.asf.changedelivery.core.domain.model.SignOff;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.DeploymentRepository;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.albertsanso.commons.query.DomainQueryHandler;
import org.albertsanso.commons.query.DomainQueryResponse;

public class FindDeploymentsQueryHandler extends DomainQueryHandler<FindDeploymentsQuery, ReleaseDeployments> {

    private final ReleaseRepository releases;
    private final DeploymentRepository deployments;
    private final DeliveryTargets targets;

    public FindDeploymentsQueryHandler(
            ReleaseRepository releases, DeploymentRepository deployments, DeliveryTargets targets) {
        this.releases = releases;
        this.deployments = deployments;
        this.targets = targets;
    }

    @Override
    public DomainQueryResponse<ReleaseDeployments> handle(FindDeploymentsQuery query) {
        var release = releases.find(query.project(), query.number()).orElse(null);
        if (release == null) {
            return DomainQueryResponse.failResponse(null);
        }
        var signed = signedAt(release);
        var found = Deployments.of(deployments, release).stream()
                .map(one -> {
                    var production = one.environment().equals(production(one.repository()));
                    return new ReleaseDeployments.Deployed(
                            one.repository(), one.environment(), one.at(), one.url(), one.reportedBy(), production,
                            production && (signed == null || one.at().isBefore(signed)));
                })
                .toList();
        var awaiting = release.ranges().stream()
                .filter(range -> range.head() != null && !range.nothingNew())
                .map(range -> range.repository())
                .filter(repository -> production(repository) != null)
                .filter(repository -> found.stream()
                        .noneMatch(one -> one.production() && one.repository().equals(repository)))
                .toList();
        return DomainQueryResponse.sucessResponse(new ReleaseDeployments(found, awaiting));
    }

    private String production(String repository) {
        return targets.find(repository).map(DeliveryTarget::production).orElse(null);
    }

    /** When the last signature was given, or null for a release that is not signed. */
    private static Instant signedAt(Release release) {
        if (!release.state().signed()) {
            return null;
        }
        return release.submission().map(ReleaseSubmission::decisions).orElse(List.of()).stream()
                .map(SignOff::decidedAt)
                .max(Comparator.naturalOrder())
                .orElse(null);
    }
}
