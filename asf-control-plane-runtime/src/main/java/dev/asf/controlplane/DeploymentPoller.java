package dev.asf.controlplane;

import dev.asf.changedelivery.core.application.checkdeployments.CheckDeploymentsCommand;
import dev.asf.platform.messaging.Lease;
import java.time.Duration;
import java.util.List;
import org.albertsanso.commons.command.CommandBus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Looks for deployments of releases in each repository that names its production environment. One that fails does not
 * keep the others from being looked at.
 */
class DeploymentPoller {

    private static final Logger LOG = LoggerFactory.getLogger(DeploymentPoller.class);

    static final String LEASE = "deployments";

    private final CommandBus commands;
    private final Lease lease;
    private final Duration held;
    private final List<String> repositories;

    DeploymentPoller(CommandBus commands, List<String> repositories, Lease lease, Duration interval) {
        this.commands = commands;
        this.repositories = List.copyOf(repositories);
        this.lease = lease;
        this.held = PullRequestPoller.heldFor(interval);
    }

    @Scheduled(fixedDelayString = "${asf.github.poll-interval}", initialDelayString = "${asf.github.poll-interval}")
    void poll() {
        for (var repository : repositories) {
            // Renewed for each. Without it another replica looks at the deployments.
            if (!lease.hold(LEASE, held)) {
                return;
            }
            try {
                commands.push(new CheckDeploymentsCommand(repository));
            } catch (RuntimeException e) {
                LOG.warn("Could not check the deployments of repository {}: {}", repository, e.toString());
            }
        }
    }
}
