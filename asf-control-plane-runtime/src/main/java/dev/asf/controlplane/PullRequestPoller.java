package dev.asf.controlplane;

import dev.asf.changedelivery.core.application.checkpullrequest.CheckPullRequestCommand;
import dev.asf.changedelivery.core.application.findfollowed.FindFollowedQuery;
import dev.asf.changedelivery.core.application.findrepeatingdiagnoses.FindRepeatingDiagnosesQuery;
import dev.asf.changedelivery.core.application.forgetbuilds.ForgetBuildsCommand;
import dev.asf.changedelivery.core.application.preparediagnosis.PrepareDiagnosisCommand;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.messaging.Lease;
import dev.asf.platform.observability.Spans;
import dev.asf.platform.observability.Telemetry;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.albertsanso.commons.command.CommandBus;
import org.albertsanso.commons.query.DomainQueryResponse;
import org.albertsanso.commons.query.QueryBus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Looks at every pull request that the factory follows, at an interval. Nothing is exposed to the platform: this
 * process calls it, and it never calls back. One that fails does not keep the others from being looked at.
 *
 * <p>Of several replicas the one that holds the lease does it, so that the platform gets no more requests than from one.
 * It keeps the lease from round to round, as it also keeps what the platform answered last.
 */
class PullRequestPoller {

    /** Below this, the limits of the platform are reached with a few dozen pull requests. */
    static final Duration MINIMUM = Duration.ofSeconds(30);

    /** For a platform on this machine, which only a test has: it has no limit to reach. */
    static final Duration LOCAL_MINIMUM = Duration.ofSeconds(1);

    static final String LEASE = "pull-requests";

    /** A lease of a few seconds would change hands whenever a round takes longer. */
    static final Duration LEASE_MINIMUM = Duration.ofMinutes(1);

    private static final Logger LOG = LoggerFactory.getLogger(PullRequestPoller.class);

    private final CommandBus commands;
    private final QueryBus queries;

    private final Lease lease;
    private final Duration held;
    private final Spans spans;
    /** Whether this process held the lease the last time, for the log only. */
    private boolean polls;

    PullRequestPoller(CommandBus commands, QueryBus queries, Lease lease, Duration interval) {
        this(commands, queries, lease, interval, MINIMUM, Spans.none());
    }

    PullRequestPoller(
            CommandBus commands, QueryBus queries, Lease lease, Duration interval, Duration minimum, Spans spans) {
        this.spans = spans;
        if (interval.compareTo(minimum) < 0) {
            throw new IllegalStateException(
                    "ASF_GITHUB_POLL_INTERVAL (asf.github.poll-interval) must be at least " + minimum.toSeconds()
                            + " seconds, not " + interval + ".");
        }
        this.commands = commands;
        this.queries = queries;
        this.lease = lease;
        this.held = heldFor(interval);
    }

    /** How long the lease of work that is done at this interval is held: a round that is late does not lose it. */
    static Duration heldFor(Duration interval) {
        var twice = interval.multipliedBy(2);
        return twice.compareTo(LEASE_MINIMUM) < 0 ? LEASE_MINIMUM : twice;
    }

    /** The shortest interval for the platform at this address. The name is not resolved, so only a literal counts. */
    static Duration minimum(String apiUrl) {
        var host = URI.create(apiUrl).getHost();
        var local = host != null && (host.equals("localhost") || host.equals("127.0.0.1") || host.equals("[::1]"));
        return local ? LOCAL_MINIMUM : MINIMUM;
    }

    /** Diagnoses whose failed jobs run again are looked at until the repetition ends. */
    private void prepareRepeated() {
        DomainQueryResponse<List<WorkItemId>> waiting = queries.push(new FindRepeatingDiagnosesQuery());
        if (!waiting.isSuccess()) {
            return;
        }
        for (var id : waiting.getResponse()) {
            try {
                commands.push(new PrepareDiagnosisCommand(id));
            } catch (RuntimeException e) {
                LOG.warn("Could not prepare the diagnosis of work item {}: {}", id, e.toString());
            }
        }
    }

    @Scheduled(fixedDelayString = "${asf.github.poll-interval}", initialDelayString = "${asf.github.poll-interval}")
    void poll() {
        if (!lease.hold(LEASE, held)) {
            polls = false;
            return;
        }
        if (!polls) {
            polls = true;
            LOG.info("This process looks at the open pull requests from now on");
        }
        try {
            commands.push(new ForgetBuildsCommand());
            prepareRepeated();
        } catch (RuntimeException e) {
            // Neither may keep the pull requests from being looked at.
            LOG.warn("Could not look after the diagnoses of builds: {}", e.toString());
        }
        DomainQueryResponse<List<WorkItemId>> followed = queries.push(new FindFollowedQuery());
        if (!followed.isSuccess()) {
            return;
        }
        for (var id : followed.getResponse()) {
            // Renewed for each, as a round can take long. Without it another replica has begun a round of its own.
            if (!lease.hold(LEASE, held)) {
                polls = false;
                LOG.warn("Another replica looks at the pull requests now, so this round ends");
                return;
            }
            try (var span = spans.open(Telemetry.PULL_REQUEST_SPAN)) {
                span.set(Telemetry.WORK_ITEM_ID, id.value().toString());
                try {
                    commands.push(new CheckPullRequestCommand(id));
                } catch (RuntimeException e) {
                    span.fail(e);
                    throw e;
                }
            } catch (RuntimeException e) {
                LOG.warn("Could not check the pull request of work item {}: {}", id, e.toString());
            }
        }
    }
}
