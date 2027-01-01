package dev.asf.controlplane;

import dev.asf.issuetracking.core.UnfinishedIssue;
import dev.asf.issuetracking.core.application.findunfinishedissues.FindUnfinishedIssuesQuery;
import dev.asf.issuetracking.core.application.reportissue.ReportIssueCommand;
import dev.asf.issuetracking.core.domain.model.TrackedRepository;
import dev.asf.platform.messaging.Lease;
import dev.asf.platform.observability.FactoryMetrics;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Brings the comments in issues in line with what is true now, on a thread of its own. Issues of a repository that is
 * not configured any more are left alone.
 */
class IssueReportSweep {

    static final String LEASE = "issue-reports";

    private static final Logger LOG = LoggerFactory.getLogger(IssueReportSweep.class);

    private final CommandBus commands;
    private final QueryBus queries;
    private final IssueSettings settings;
    private final Lease lease;
    private final Duration held;
    private final FactoryMetrics metrics;
    private final ExecutorService executor =
            Executors.newSingleThreadExecutor(Thread.ofPlatform().name("issue-report-").factory());
    private final AtomicBoolean running = new AtomicBoolean();

    IssueReportSweep(
            CommandBus commands,
            QueryBus queries,
            IssueSettings settings,
            Lease lease,
            Duration interval,
            FactoryMetrics metrics) {
        if (!interval.isPositive()) {
            throw new IllegalStateException(
                    "ASF_ISSUE_REPORT_INTERVAL (asf.issues.report-interval) must be above zero, not " + interval + ".");
        }
        this.commands = commands;
        this.queries = queries;
        this.settings = settings;
        this.lease = lease;
        this.held = PullRequestPoller.heldFor(interval);
        this.metrics = metrics;
    }

    @Scheduled(fixedDelayString = "${asf.issues.report-interval}")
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

    void round() {
        if (!lease.hold(LEASE, held)) {
            return;
        }
        var repositories = settings.repositories().stream()
                .collect(Collectors.toMap(TrackedRepository::name, Function.identity()));
        DomainQueryResponse<List<UnfinishedIssue>> unfinished = queries.push(new FindUnfinishedIssuesQuery());
        for (var issue : unfinished.getResponse()) {
            var repository = repositories.get(issue.repository());
            if (repository == null) {
                continue;
            }
            if (!lease.hold(LEASE, held)) {
                return;
            }
            try {
                var response = commands.push(new ReportIssueCommand(repository, issue.label()));
                if (response.getResponse() instanceof Integer failed) {
                    for (var i = 0; i < failed; i++) {
                        metrics.issueCommentFailed(repository.name());
                    }
                }
            } catch (RuntimeException e) {
                LOG.warn("Could not report to an issue of repository {}: {}", repository.name(), e.toString());
            }
        }
    }

    @PreDestroy
    void stop() {
        executor.shutdownNow();
    }
}
