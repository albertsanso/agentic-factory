package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.Deployment;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.port.DeploymentRepository;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;

/** Records a deployment, however it is known, and says when it brought a repository into production. */
public class Deployments {

    private final DeploymentRepository deployments;
    private final DeliveryTargets targets;

    public Deployments(DeploymentRepository deployments, DeliveryTargets targets) {
        this.deployments = deployments;
        this.targets = targets;
    }

    public void record(Release release, Deployment deployment) {
        var production = targets.find(deployment.repository())
                .map(DeliveryTarget::production)
                .orElse(null);
        if (deployment.environment().equals(production)
                && deployments.of(release.project(), release.number()).stream()
                        .noneMatch(known -> known.repository().equals(deployment.repository())
                                && known.environment().equals(production))) {
            release.ranges().stream()
                    .filter(range -> range.repository().equals(deployment.repository()) && range.contents() != null)
                    .map(ReleaseRange::contents)
                    .findFirst()
                    .ifPresent(contents -> deployment.reachedProduction(
                            release.version(),
                            contents.work().stream().map(work -> work.workItemId()).toList()));
        }
        deployments.add(deployment);
    }
}
