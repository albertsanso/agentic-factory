package dev.asf.controlplane;

import dev.asf.changedelivery.core.application.checkbranch.CheckBranchCommand;
import dev.asf.platform.messaging.Lease;
import java.time.Duration;
import java.util.List;
import org.albertsanso.commons.command.CommandBus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Looks at every watched base branch, at the interval of followed pull requests. One that fails holds up no other.
 * Of several replicas the one that holds the lease does it, as {@link PullRequestPoller} does.
 */
class BuildWatchPoller {

    private static final Logger LOG = LoggerFactory.getLogger(BuildWatchPoller.class);

    static final String LEASE = "watched-branches";

    private final CommandBus commands;
    private final Lease lease;
    private final Duration held;
    private final List<String> repositories;

    BuildWatchPoller(CommandBus commands, List<String> repositories, Lease lease, Duration interval) {
        this.lease = lease;
        this.held = PullRequestPoller.heldFor(interval);
        this.commands = commands;
        this.repositories = List.copyOf(repositories);
    }

    @Scheduled(fixedDelayString = "${asf.github.poll-interval}", initialDelayString = "${asf.github.poll-interval}")
    void poll() {
        for (var repository : repositories) {
            // Renewed for each. Without it another replica looks at the branches.
            if (!lease.hold(LEASE, held)) {
                return;
            }
            try {
                commands.push(new CheckBranchCommand(repository));
            } catch (RuntimeException e) {
                LOG.warn("Could not check the builds of repository {}: {}", repository, e.toString());
            }
        }
    }
}
