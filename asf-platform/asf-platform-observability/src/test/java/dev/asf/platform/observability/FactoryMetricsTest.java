package dev.asf.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.agentexecution.api.DefectsFound;
import dev.asf.agentexecution.api.ModelCallUsage;
import dev.asf.agentexecution.api.ModelUsageRecorded;
import dev.asf.agentexecution.api.RunCompleted;
import dev.asf.agentexecution.api.RunCosts;
import dev.asf.agentexecution.api.RunFailed;
import dev.asf.governance.api.GateDecided;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.api.ReworkRoundStarted;
import dev.asf.workmanagement.api.WorkItemBlocked;
import dev.asf.workmanagement.api.WorkItemCancelled;
import dev.asf.workmanagement.api.WorkItemDone;
import dev.asf.workmanagement.api.WorkItemStatus;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;

class FactoryMetricsTest {

    private static final Instant NOW = Instant.parse("2026-12-16T12:00:00Z");
    private static final WorkflowRef WORKFLOW = new WorkflowRef("simple", "1.1.0");

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final WorkItemId workItem = new WorkItemId(UUID.randomUUID());
    private final RunId run = new RunId(UUID.randomUUID());
    private boolean costsFail;

    private final RunCosts costs = new RunCosts() {
            @Override
            public java.util.Map<WorkItemId, Cost> ofWorkItems(java.util.Collection<WorkItemId> ids) {
                throw new UnsupportedOperationException();
            }

        @Override
        public Optional<RunCost> ofRun(RunId id) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Cost ofWorkItem(WorkItemId id) {
            if (costsFail) {
                throw new IllegalStateException("no database");
            }
            return new Cost(new BigDecimal("1.25"), true);
        }
    };

    private final FactoryMetrics metrics = new FactoryMetrics(
            meters,
            costs,
            () -> Map.of(WorkItemStatus.BLOCKED, 3L),
            Runnable::run,
            Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void aFinishedWorkItemIsCountedWithItsLeadTimeAndCost() {
        metrics.appended(new WorkItemDone(workItem, "demo", WORKFLOW, NOW.minusSeconds(60)));
        metrics.appended(new WorkItemCancelled(workItem, "demo", WORKFLOW, NOW.minusSeconds(30)));

        for (var outcome : new String[] {"done", "cancelled"}) {
            var tags = new String[] {"repository", "demo", "workflow", "simple@1.1.0", "outcome", outcome};
            assertThat(meters.get("asf.work_item.finished").tags(tags).counter().count()).isOne();
            assertThat(meters.get("asf.work_item.cost").tags(tags).summary().totalAmount()).isEqualTo(1.25);
        }
        assertThat(meters.get("asf.work_item.lead_time")
                        .tag("outcome", "done")
                        .timer()
                        .totalTime(TimeUnit.SECONDS))
                .isEqualTo(60);
    }

    @Test
    void workOfAnOlderReleaseIsCountedWithoutWhatItDoesNotSay() {
        metrics.appended(new WorkItemCancelled(workItem, null, null, null));

        assertThat(meters.get("asf.work_item.finished")
                        .tags("repository", "unknown", "workflow", "unknown")
                        .counter()
                        .count())
                .isOne();
        assertThat(meters.find("asf.work_item.lead_time").timer()).isNull();
    }

    @Test
    void aFailingCostLookupLeavesTheOtherMetrics() {
        costsFail = true;

        metrics.appended(new WorkItemDone(workItem, "demo", WORKFLOW, NOW.minusSeconds(60)));

        assertThat(meters.get("asf.work_item.finished").counter().count()).isOne();
        assertThat(meters.get("asf.work_item.lead_time").timer().count()).isOne();
        assertThat(meters.find("asf.work_item.cost").summary()).isNull();
    }

    @Test
    void roundsAndBlocksAreCountedByWhyTheyHappened() {
        metrics.appended(new ReworkRoundStarted(workItem, "demo", WORKFLOW, "defects"));
        metrics.appended(new WorkItemBlocked(workItem, "demo", "stage", java.util.List.of("coder")));

        assertThat(meters.get("asf.work_item.rework_rounds").tag("cause", "defects").counter().count())
                .isOne();
        assertThat(meters.get("asf.work_item.blocked").tag("reason", "stage").counter().count())
                .isOne();
    }

    @Test
    void finishedRunsAreCountedByRoleAndStatus() {
        metrics.appended(new RunCompleted(run, workItem, "implement", "coder", 1));
        metrics.appended(new DefectsFound(run, workItem, "test", "findings", "tester", 1));
        metrics.appended(new RunFailed(run, workItem, "implement", "reason", "coder", 3));

        for (var status : new String[] {"succeeded", "failed"}) {
            assertThat(meters.get("asf.run.finished").tags("role", "coder", "status", status).counter().count())
                    .isOne();
        }
        assertThat(meters.get("asf.run.finished").tags("role", "tester", "status", "defects_found").counter().count())
                .isOne();
        var attempts = meters.get("asf.run.attempts").tag("role", "coder").summary();
        assertThat(attempts.count()).isEqualTo(2);
        assertThat(attempts.totalAmount()).isEqualTo(4);
    }

    @Test
    void theCostOfModelCallsIsAddedByRoleAndModel() {
        metrics.appended(new ModelUsageRecorded(
                UUID.randomUUID(),
                run,
                workItem,
                "implement",
                "coder",
                NOW,
                List.of(
                        new ModelCallUsage.Attempt("priced", 1, 0, 0, 0, 1, new BigDecimal("0.5")),
                        new ModelCallUsage.Attempt("unpriced", 1, 0, 0, 0, 1, null)),
                List.of(),
                null));

        assertThat(meters.get("asf.model.cost").tags("role", "coder", "model", "priced").counter().count())
                .isEqualTo(0.5);
        assertThat(meters.find("asf.model.cost").tag("model", "unpriced").counter()).isNull();
    }

    @Test
    void whatIssuesStartAndRefuseAndCommentsThatFailedAreCounted() {
        metrics.issueWorkStarted("demo");
        metrics.issueRefused("demo", "edited");
        metrics.issueCommentFailed("demo");

        assertThat(meters.get("asf.issue.started").tag("repository", "demo").counter().count()).isOne();
        assertThat(meters.get("asf.issue.refused").tags("repository", "demo", "reason", "edited").counter().count())
                .isOne();
        assertThat(meters.get("asf.issue.comment_failed").tag("repository", "demo").counter().count()).isOne();
    }

    @Test
    void theTimeAGateWaitedIsRecorded() {
        metrics.appended(new GateDecided(
                UUID.randomUUID(), workItem, "test", run, false, "bob", "No", NOW.minusSeconds(120)));

        assertThat(meters.get("asf.gate.wait")
                        .tags("stage", "test", "decision", "changes_requested")
                        .timer()
                        .totalTime(TimeUnit.SECONDS))
                .isEqualTo(120);
    }

    @Test
    void theWorkItemsInEachStatusAreReadWhenAsked() {
        assertThat(meters.get("asf.work_item.in_status").tag("status", "blocked").gauge().value())
                .isEqualTo(3);
        assertThat(meters.get("asf.work_item.in_status").tag("status", "done").gauge().value())
                .isZero();
    }

    @Test
    void noLabelNamesAWorkItemOrARun() {
        metrics.appended(new WorkItemDone(workItem, "demo", WORKFLOW, NOW));
        metrics.appended(new RunCompleted(run, workItem, "implement", "coder", 1));

        assertThat(meters.getMeters())
                .flatExtracting(meter -> meter.getId().getTags())
                .noneMatch(tag -> tag.getValue().contains(workItem.value().toString())
                        || tag.getValue().contains(run.value().toString()));
    }
}
