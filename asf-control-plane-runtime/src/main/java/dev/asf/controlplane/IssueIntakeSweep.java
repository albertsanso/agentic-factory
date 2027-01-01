package dev.asf.controlplane;

import dev.asf.issuetracking.core.IssueRound;
import dev.asf.issuetracking.core.application.lookatissues.LookAtIssuesCommand;
import dev.asf.issuetracking.core.application.takeanswers.TakeAnswersCommand;
import dev.asf.platform.messaging.Lease;
import dev.asf.platform.observability.FactoryMetrics;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import org.albertsanso.commons.command.CommandBus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Looks at the labelled issues and at the answers in them, at the interval of GitHub, on a thread of its own: GitHub
 * can be slow, and nothing else waits for it. Of several replicas the one that holds the lease does it.
 */
class IssueIntakeSweep {

    static final String LEASE = "issues";

    private static final Logger LOG = LoggerFactory.getLogger(IssueIntakeSweep.class);

    private final CommandBus commands;
    private final IssueSettings settings;
    private final Lease lease;
    private final Duration held;
    private final FactoryMetrics metrics;
    private final ExecutorService executor =
            Executors.newSingleThreadExecutor(Thread.ofPlatform().name("issue-intake-").factory());
    private final AtomicBoolean running = new AtomicBoolean();

    IssueIntakeSweep(
            CommandBus commands, IssueSettings settings, Lease lease, Duration interval, FactoryMetrics metrics) {
        this.commands = commands;
        this.settings = settings;
        this.lease = lease;
        this.held = PullRequestPoller.heldFor(interval);
        this.metrics = metrics;
    }

    @Scheduled(fixedDelayString = "${asf.github.poll-interval}", initialDelayString = "${asf.github.poll-interval}")
    void sweep() {
        if (!settings.repositories().isEmpty() && running.compareAndSet(false, true)) {
            executor.execute(() -> {
                try {
                    round();
                } finally {
                    running.set(false);
                }
            });
        }
    }

    /** One that fails does not keep the others from being looked at. */
    void round() {
        for (var repository : settings.repositories()) {
            // Renewed for each, as a round can take long.
            if (!lease.hold(LEASE, held)) {
                return;
            }
            try {
                var response = commands.push(new LookAtIssuesCommand(repository));
                if (response.getResponse() instanceof IssueRound round) {
                    for (var i = 0; i < round.started(); i++) {
                        metrics.issueWorkStarted(repository.name());
                    }
                    round.refused().forEach(reason ->
                            metrics.issueRefused(repository.name(), reason.name().toLowerCase(Locale.ROOT)));
                }
                commands.push(new TakeAnswersCommand(repository));
            } catch (RuntimeException e) {
                LOG.warn("Could not look at the issues of repository {}: {}", repository.name(), e.toString());
            }
        }
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }
}
