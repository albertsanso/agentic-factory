package dev.asf.changedelivery.core;

import dev.asf.changedelivery.core.domain.model.Deployment;
import dev.asf.changedelivery.core.domain.model.Release;
import dev.asf.changedelivery.core.domain.model.ReleaseRange;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.DeploymentRepository;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/** Records a deployment, however it is known, and says when it brought a repository into production. */
public class Deployments {

    private final DeploymentRepository deployments;
    private final DeliveryTargets targets;

    public Deployments(DeploymentRepository deployments, DeliveryTargets targets) {
        this.deployments = deployments;
        this.targets = targets;
    }

    /** {@code release} is the one that claims the deployment, or null. */
    public void record(Release release, Deployment deployment) {
        if (isProduction(deployment)) {
            deployment.reachedProduction();
            if (release != null) {
                releaseReachedProduction(release, deployment);
            }
        }
        deployments.add(deployment);
    }

    /** A release holds the commit of a deployment that was recorded before. */
    public void claim(Release release, Deployment deployment) {
        deployment.claimedBy(release);
        if (isProduction(deployment)) {
            releaseReachedProduction(release, deployment);
        }
        deployments.claim(deployment);
    }

    /** Those of a release: what it claimed, and what no release claimed of its commits. The earliest first. */
    public static List<Deployment> of(DeploymentRepository deployments, Release release) {
        var unclaimed = release.ranges().stream()
                .filter(range -> range.head() != null && !range.nothingNew())
                .flatMap(range -> deployments.unclaimed(range.repository(), range.head()).stream());
        return Stream.concat(deployments.of(release.project(), release.number()).stream(), unclaimed)
                .sorted(Comparator.comparing(Deployment::at).thenComparing(Deployment::repository))
                .toList();
    }

    private boolean isProduction(Deployment deployment) {
        return targets.find(deployment.repository())
                .map(DeliveryTarget::production)
                .filter(Objects::nonNull)
                .map(deployment.environment()::equals)
                .orElse(false);
    }

    private void releaseReachedProduction(Release release, Deployment deployment) {
        var first = deployments.of(release.project(), release.number()).stream()
                .noneMatch(known -> !known.id().equals(deployment.id())
                        && known.repository().equals(deployment.repository())
                        && known.environment().equals(deployment.environment()));
        if (!first) {
            return;
        }
        release.ranges().stream()
                .filter(range -> range.repository().equals(deployment.repository()) && range.contents() != null)
                .map(ReleaseRange::contents)
                .findFirst()
                .ifPresent(contents -> deployment.reachedProduction(
                        release.version(),
                        contents.work().stream().map(work -> work.workItemId()).toList()));
    }
}
