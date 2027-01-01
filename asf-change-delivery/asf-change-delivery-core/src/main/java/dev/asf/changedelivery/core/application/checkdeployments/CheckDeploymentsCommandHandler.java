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
 * First a signed release claims what was recorded of its commits before. Then, of the newest deployments on the
 * platform, those that succeeded are recorded: to production any, and elsewhere those of the commit of a release once
 * a release of the repository is tagged. A failed one is left alone.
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
        var record = new Deployments(deployments, targets);
        var byCommit = new HashMap<String, Release>();
        var tagged = false;
        for (var release : releases.holding(repository)) {
            for (var range : release.ranges()) {
                if (range.repository().equals(repository) && range.head() != null && !range.nothingNew()) {
                    byCommit.put(range.head(), release);
                    tagged |= range.tag() != null;
                    if (release.state().signed()) {
                        deployments.unclaimed(repository, range.head())
                                .forEach(deployment -> record.claim(release, deployment));
                    }
                }
            }
        }
        var credential = host.deploymentCredential(target.github()).orElse(null);
        if (credential == null) {
            return done;
        }
        var recorded = deployments.platformIds(repository);
        for (var found : host.deployments(credential, target.github()).reversed()) {
            var release = tagged ? byCommit.get(found.commit()) : null;
            var production = found.environment().equals(target.production());
            if (recorded.contains(found.id()) || (release == null && !production)) {
                continue;
            }
            // The newest first: the last success is the moment at which it succeeded.
            host.deploymentStatuses(credential, target.github(), found.id()).stream()
                    .filter(status -> status.state().equals("success"))
                    .reduce((_, earlier) -> earlier)
                    .ifPresent(success -> record.record(release, release == null
                            ? Deployment.unclaimed(
                                    repository, found.commit(), found.environment(), success.at(), success.url(),
                                    found.id(), null)
                            : Deployment.of(
                                    release, repository, found.environment(), success.at(), success.url(),
                                    found.id(), null)));
        }
        return done;
    }
}
