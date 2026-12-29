package dev.asf.controlplane;

import dev.asf.changedelivery.core.application.checkbranch.CheckBranchCommand;
import java.util.List;
import org.albertsanso.commons.command.CommandBus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/** Looks at every watched base branch, at the interval of followed pull requests. One that fails holds up no other. */
class BuildWatchPoller {

    private static final Logger LOG = LoggerFactory.getLogger(BuildWatchPoller.class);

    private final CommandBus commands;
    private final List<String> repositories;

    BuildWatchPoller(CommandBus commands, List<String> repositories) {
        this.commands = commands;
        this.repositories = List.copyOf(repositories);
    }

    @Scheduled(fixedDelayString = "${asf.github.poll-interval}", initialDelayString = "${asf.github.poll-interval}")
    void poll() {
        for (var repository : repositories) {
            try {
                commands.push(new CheckBranchCommand(repository));
            } catch (RuntimeException e) {
                LOG.warn("Could not check the builds of repository {}: {}", repository, e.toString());
            }
        }
    }
}
