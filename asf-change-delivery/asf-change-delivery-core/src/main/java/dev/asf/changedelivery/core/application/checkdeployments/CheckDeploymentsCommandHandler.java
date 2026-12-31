package dev.asf.changedelivery.core.application.checkdeployments;

import dev.asf.changedelivery.core.Deployments;
import dev.asf.changedelivery.core.domain.model.Deployment;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.DeploymentRepository;
import dev.asf.changedelivery.core.domain.port.ReleaseRepository;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import java.util.HashMap;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * Nothing is asked of the platform before a release of the repository is tagged. Of the newest deployments, those of the
 * commit of a release that succeeded are recorded; a failed one is left alone.
 */
public class CheckDeploymentsCommandHandler extends DomainCommandHandler<CheckDeploymentsCommand> {

    private final ReleaseRepository releases;
    private final DeploymentRepository deployments;
    private final DeliveryTargets targets;
    private final SourceHost host;

    public CheckDeploymentsCommandHandler(
            ReleaseRepository releases, DeploymentRepository deployments, DeliveryTargets targets, SourceHost host) {
        this.releases = releases;
        this.deployments = deployments;
        this.targets = targets;
        this.host = host;
    }

    @Override
    public DomainCommandResponse handle(CheckDeploymentsCommand command) {
        var done = DomainCommandResponse.successResponse(command.repository());
        var repository = command.repository();
        var target = targets.find(repository).orElse(null);
        if (target == null || target.production() == null) {
            return done;
        }
        var byCommit = new HashMap<String, Release>();
        var tagged = false;
        for (var release : releases.holding(repository)) {
            for (var range : release.ranges()) {
                if (range.repository().equals(repository) && range.head() != null && !range.nothingNew()) {
                    byCommit.put(range.head(), release);
                    tagged |= range.tag() != null;
                }
            }
        }
        if (!tagged) {
            return done;
        }
        var credential = host.deploymentCredential(target.github()).orElse(null);
        if (credential == null) {
            return done;
        }
        var recorded = deployments.platformIds(repository);
        var record = new Deployments(deployments, targets);
        for (var found : host.deployments(credential, target.github()).reversed()) {
            var release = byCommit.get(found.commit());
            if (release == null || recorded.contains(found.id())) {
                continue;
            }
            // The newest first: the last success is the moment at which it succeeded.
            host.deploymentStatuses(credential, target.github(), found.id()).stream()
                    .filter(status -> status.state().equals("success"))
                    .reduce((_, earlier) -> earlier)
                    .ifPresent(success -> record.record(release, Deployment.of(
                            release, repository, found.environment(), success.at(), success.url(), found.id(),
                            null)));
        }
        return done;
    }
}
