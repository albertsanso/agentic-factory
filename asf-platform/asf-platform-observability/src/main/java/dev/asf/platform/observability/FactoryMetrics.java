package dev.asf.platform.observability;

import dev.asf.agentexecution.api.DefectsFound;
import dev.asf.agentexecution.api.ModelUsageRecorded;
import dev.asf.agentexecution.api.RunCompleted;
import dev.asf.agentexecution.api.RunCosts;
import dev.asf.agentexecution.api.RunFailed;
import dev.asf.governance.api.GateDecided;
import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.platform.messaging.OutboxListener;
import dev.asf.workmanagement.api.ReworkRoundStarted;
import dev.asf.workmanagement.api.WorkItemBlocked;
import dev.asf.workmanagement.api.WorkItemCancelled;
import dev.asf.workmanagement.api.WorkItemDone;
import dev.asf.workmanagement.api.WorkItemStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The metrics of flow, quality and cost, counted from events as they are appended: each change of state once,
 * however often its event is delivered. No label names a work item or a run, as each would make a series.
 */
public class FactoryMetrics implements OutboxListener {

    private static final Logger log = LoggerFactory.getLogger(FactoryMetrics.class);

    /** From an intent that needed no person to one that waited for weeks. */
    private static final Duration[] LEAD_TIMES = {
        Duration.ofMinutes(5), Duration.ofMinutes(15), Duration.ofHours(1), Duration.ofHours(4),
        Duration.ofHours(12), Duration.ofDays(1), Duration.ofDays(3), Duration.ofDays(7), Duration.ofDays(30)
    };

    private static final Duration[] GATE_WAITS = {
        Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(15), Duration.ofHours(1),
        Duration.ofHours(4), Duration.ofDays(1), Duration.ofDays(3), Duration.ofDays(7)
    };

    private static final double[] COSTS_USD = {0.1, 0.5, 1, 2, 5, 10, 20, 40, 80, 160};
    private static final double[] ATTEMPTS = {1, 2, 3, 5};

    /** All gauges of one export read the same count. */
    private static final Duration COUNTS_LAST = Duration.ofSeconds(5);

    private final MeterRegistry meters;
    private final RunCosts costs;
    private final Supplier<Map<WorkItemStatus, Long>> statuses;
    private final Executor afterwards;
    private final Clock clock;

    private Map<WorkItemStatus, Long> counts;
    private Instant countedAt;

    /** {@code afterwards} runs the lookup of a cost, away from the thread that committed. */
    public FactoryMetrics(
            MeterRegistry meters,
            RunCosts costs,
            Supplier<Map<WorkItemStatus, Long>> statuses,
            Executor afterwards,
            Clock clock) {
        this.meters = meters;
        this.costs = costs;
        this.statuses = statuses;
        this.afterwards = afterwards;
        this.clock = clock;
        for (var status : WorkItemStatus.values()) {
            Gauge.builder("asf.work_item.in_status", this, metrics -> metrics.count(status))
                    .tag("status", lower(status.name()))
                    .strongReference(true)
                    .register(meters);
        }
    }

    @Override
    public void appended(DomainEvent event) {
        switch (event) {
            case WorkItemDone e -> finished(e.workItemId(), e.repository(), e.workflow(), e.receivedAt(), "done");
            case WorkItemCancelled e -> finished(
                    e.workItemId(), e.repository(), e.workflow(), e.receivedAt(), "cancelled");
            case ReworkRoundStarted e -> Counter.builder("asf.work_item.rework_rounds")
                    .tags("repository", e.repository(), "workflow", name(e.workflow()), "cause", e.cause())
                    .register(meters)
                    .increment();
            case WorkItemBlocked e -> Counter.builder("asf.work_item.blocked")
                    .tags("repository", e.repository(), "reason", e.reason())
                    .register(meters)
                    .increment();
            case RunCompleted e -> runFinished(e.agentRole(), "succeeded", e.attempts());
            case DefectsFound e -> runFinished(e.agentRole(), "defects_found", e.attempts());
            case RunFailed e -> runFinished(e.agentRole(), "failed", e.attempts());
            case ModelUsageRecorded e -> e.usages().stream()
                    // A model without a price has no known cost.
                    .filter(usage -> usage.costUsd() != null)
                    .forEach(usage -> Counter.builder("asf.model.cost")
                            .baseUnit("USD")
                            .tags("role", e.agentRole(), "model", usage.model())
                            .register(meters)
                            .increment(usage.costUsd().doubleValue()));
            case GateDecided e -> {
                if (e.openedAt() != null) {
                    Timer.builder("asf.gate.wait")
                            .tags("stage", e.stage(), "decision", e.approved() ? "approved" : "changes_requested")
                            .serviceLevelObjectives(GATE_WAITS)
                            .register(meters)
                            .record(Duration.between(e.openedAt(), clock.instant()));
                }
            }
            default -> {}
        }
    }

    /** {@code repository}, {@code workflow} and {@code receivedAt} are null for work of an older release. */
    private void finished(
            WorkItemId workItem, String repository, WorkflowRef workflow, Instant receivedAt, String outcome) {
        var tags = new String[] {
            "repository", repository == null ? "unknown" : repository, "workflow", name(workflow), "outcome", outcome
        };
        Counter.builder("asf.work_item.finished").tags(tags).register(meters).increment();
        if (receivedAt != null) {
            Timer.builder("asf.work_item.lead_time")
                    .tags(tags)
                    .serviceLevelObjectives(LEAD_TIMES)
                    .register(meters)
                    .record(Duration.between(receivedAt, clock.instant()));
        }
        afterwards.execute(() -> {
            try {
                // Before the summary is registered, which a failing lookup must not leave behind empty.
                var cost = costs.ofWorkItem(workItem).costUsd().doubleValue();
                DistributionSummary.builder("asf.work_item.cost")
                        .baseUnit("USD")
                        .tags(tags)
                        .serviceLevelObjectives(COSTS_USD)
                        .register(meters)
                        .record(cost);
            } catch (RuntimeException e) {
                log.warn("No cost for the metrics of work item {}: {}", workItem.value(), e.toString());
            }
        });
    }

    /** A chat message was sent, about a notice of this kind. */
    public void notificationSent(String kind) {
        Counter.builder("asf.notification.sent").tags("kind", kind).register(meters).increment();
    }

    /** A chat message was refused for good, or given up. */
    public void notificationFailed(String kind) {
        Counter.builder("asf.notification.failed").tags("kind", kind).register(meters).increment();
    }

    /** A label of an issue started work. */
    public void issueWorkStarted(String repository) {
        Counter.builder("asf.issue.started").tags("repository", repository).register(meters).increment();
    }

    /** A label of an issue started nothing, and the issue says why. */
    public void issueRefused(String repository, String reason) {
        Counter.builder("asf.issue.refused")
                .tags("repository", repository, "reason", reason)
                .register(meters)
                .increment();
    }

    /** A comment in an issue could not be posted or changed. */
    public void issueCommentFailed(String repository) {
        Counter.builder("asf.issue.comment_failed").tags("repository", repository).register(meters).increment();
    }

    /** Whether the connection to the chat system stands: 1 or 0. */
    public void chatConnection(BooleanSupplier connected) {
        Gauge.builder("asf.notification.connected", () -> connected.getAsBoolean() ? 1 : 0)
                .strongReference(true)
                .register(meters);
    }

    private void runFinished(String role, String status, Integer attempts) {
        var agent = role == null ? "unknown" : role;
        Counter.builder("asf.run.finished")
                .tags("role", agent, "status", status)
                .register(meters)
                .increment();
        if (attempts != null) {
            DistributionSummary.builder("asf.run.attempts")
                    .tags("role", agent)
                    .serviceLevelObjectives(ATTEMPTS)
                    .register(meters)
                    .record(attempts);
        }
    }

    private synchronized double count(WorkItemStatus status) {
        var now = clock.instant();
        if (countedAt == null || now.isAfter(countedAt.plus(COUNTS_LAST))) {
            try {
                counts = statuses.get();
            } catch (RuntimeException e) {
                log.warn("Work items not counted: {}", e.toString());
                counts = null;
            }
            countedAt = now;
        }
        return counts == null ? Double.NaN : counts.getOrDefault(status, 0L);
    }

    private static String name(WorkflowRef workflow) {
        return workflow == null ? "unknown" : workflow.toString();
    }

    private static String lower(String name) {
        return name.toLowerCase(Locale.ROOT);
    }
}
