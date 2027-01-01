package dev.asf.changedelivery.core.application.readdeployedwork;

import dev.asf.changedelivery.core.CommittedWork;
import dev.asf.changedelivery.core.DeliveryRefused;
import dev.asf.changedelivery.core.domain.model.Deployment;
import dev.asf.changedelivery.core.domain.model.ReleaseContents;
import dev.asf.changedelivery.core.domain.port.ChangeSetRepository;
import dev.asf.changedelivery.core.domain.port.DeliveryTargets;
import dev.asf.changedelivery.core.domain.port.DeploymentRepository;
import dev.asf.changedelivery.core.domain.port.SourceHost;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/**
 * The commits since the deployment to production before it. The first one that is known has nothing to compare with,
 * and an earlier commit that is deployed again brings nothing. A failure that repeating cannot fix says nothing of the
 * work; any other one leaves the event to be retried.
 */
public class ReadDeployedWorkCommandHandler extends DomainCommandHandler<ReadDeployedWorkCommand> {

    private final DeploymentRepository deployments;
    private final ChangeSetRepository changeSets;
    private final DeliveryTargets targets;
    private final SourceHost host;

    public ReadDeployedWorkCommandHandler(
            DeploymentRepository deployments,
            ChangeSetRepository changeSets,
            DeliveryTargets targets,
            SourceHost host) {
        this.deployments = deployments;
        this.changeSets = changeSets;
        this.targets = targets;
        this.host = host;
    }

    @Override
    public DomainCommandResponse handle(ReadDeployedWorkCommand command) {
        deployments.find(command.deploymentId()).ifPresent(this::read);
        return DomainCommandResponse.successResponse(command.deploymentId());
    }

    private void read(Deployment deployment) {
        var target = targets.find(deployment.repository()).orElse(null);
        var previous = deployments.before(deployment).map(Deployment::commit).orElse(null);
        if (target == null || deployment.commit() == null || previous == null
                || previous.equals(deployment.commit())) {
            return;
        }
        try {
            var credential = host.credential(target.github());
            var base = target.base() != null ? target.base() : host.defaultBranch(credential, target.github());
            var comparison = host.compare(credential, target.github(), previous, deployment.commit());
            if (!comparison.descends()) {
                return;
            }
            var items = new CommittedWork(changeSets, host)
                    .of(deployment.repository(), target.github(), credential, base, deployment.commit(), comparison)
                    .work()
                    .stream()
                    .map(ReleaseContents.Work::workItemId)
                    .toList();
            if (!items.isEmpty()) {
                deployment.brought(items);
                deployments.publish(deployment);
            }
        } catch (DeliveryRefused e) {
            // Nothing is known of the work of this deployment.
        }
    }
}
