package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.agentexecution.api.FailureCause;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.governance.api.GateDecided;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.api.WorkItemBlocked;
import dev.asf.workmanagement.api.WorkItemCancelled;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * What older releases record, read by this one, and the other way round. With the strictest settings of Jackson, which
 * refuse a missing primitive.
 */
class OlderReleasesTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void eventsOfAnOlderReleaseAreReadWithoutTheNewFields() {
        var workItem = new WorkItemId(UUID.randomUUID());
        var cancelled = json.readValue(
                json.writeValueAsString(new CancelledBefore(workItem)), WorkItemCancelled.class);
        assertThat(cancelled).isEqualTo(new WorkItemCancelled(workItem, null, null, null));

        var decided = new DecidedBefore(
                UUID.randomUUID(), workItem, "test", new RunId(UUID.randomUUID()), true, "bob", null);
        assertThat(json.readValue(json.writeValueAsString(decided), GateDecided.class))
                .isEqualTo(new GateDecided(
                        decided.gateId(), workItem, "test", decided.runId(), true, "bob", null, null));
    }

    @Test
    void anOlderReleaseReadsTheChangedEvents() {
        var workItem = new WorkItemId(UUID.randomUUID());
        var cancelled = new WorkItemCancelled(workItem, "demo", new WorkflowRef("simple", "1.1.0"), Instant.now());
        assertThat(json.readValue(json.writeValueAsString(cancelled), CancelledBefore.class))
                .isEqualTo(new CancelledBefore(workItem));

        var run = new RunId(UUID.randomUUID());
        var gate = UUID.randomUUID();
        var decided = new GateDecided(gate, workItem, "test", run, false, "bob", "No", Instant.now());
        assertThat(json.readValue(json.writeValueAsString(decided), DecidedBefore.class))
                .isEqualTo(new DecidedBefore(gate, workItem, "test", run, false, "bob", "No"));
    }

    @Test
    void eventsOfRunsFromBeforeThereWereTasksHaveNone() {
        var workItem = new WorkItemId(UUID.randomUUID());
        var run = new RunId(UUID.randomUUID());
        var completed = new CompletedBefore(run, workItem, "implement", "coder", 1);
        assertThat(json.readValue(json.writeValueAsString(completed), dev.asf.agentexecution.api.RunCompleted.class))
                .isEqualTo(new dev.asf.agentexecution.api.RunCompleted(run, workItem, "implement", "coder", 1));
        assertThat(json.readValue(
                                json.writeValueAsString(new dev.asf.agentexecution.api.RunCompleted(
                                        run, workItem, "implement", "coder", 1, "T1")),
                                CompletedBefore.class))
                .isEqualTo(completed);

        // A reference in the grant of an older control plane names no merge.
        assertThat(json.readValue(
                                "{\"baseCommit\":\"abc\",\"sha256\":\"f\",\"threeWay\":false}",
                                dev.asf.agentexecution.api.ChangeReference.class)
                        .merge())
                .isFalse();
    }

    @Test
    void aBlockFromBeforeRoundsWereAttributedNamesNoRoles() {
        var workItem = new WorkItemId(UUID.randomUUID());
        var before = new BlockedBefore(workItem, "demo", "stage");
        assertThat(json.readValue(json.writeValueAsString(before), WorkItemBlocked.class))
                .isEqualTo(new WorkItemBlocked(workItem, "demo", "stage", null));

        var now = new WorkItemBlocked(workItem, "demo", "stage", List.of("coder", "tester"));
        assertThat(json.readValue(json.writeValueAsString(now), WorkItemBlocked.class)).isEqualTo(now);
        assertThat(json.readValue(json.writeValueAsString(now), BlockedBefore.class)).isEqualTo(before);
    }

    private record BlockedBefore(WorkItemId workItemId, String repository, String reason) {}

    private record CompletedBefore(
            RunId runId, WorkItemId workItemId, String stage, String agentRole, Integer attempts) {}

    @Test
    void aFailureWithoutACauseIsThatOfTheFactory() {
        assertThat(json.readValue("{\"reason\":\"It broke\"}", RunResult.Failed.class))
                .isEqualTo(new RunResult.Failed("It broke", FailureCause.FACTORY));
        // Nor does a worker of the release after that say whether the agent asked something.
        assertThat(json.readValue("{\"reason\":\"Which one?\",\"cause\":\"AGENT\"}", RunResult.Failed.class))
                .isEqualTo(new RunResult.Failed("Which one?", FailureCause.AGENT, false));
        var question = new RunResult.Failed("Which one?", FailureCause.AGENT, true);
        assertThat(json.readValue(json.writeValueAsString(question), RunResult.Failed.class)).isEqualTo(question);
    }

    /** The events as the release before recorded and read them. */
    private record CancelledBefore(WorkItemId workItemId) {}

    private record DecidedBefore(
            UUID gateId,
            WorkItemId workItemId,
            String stage,
            RunId runId,
            boolean approved,
            String approver,
            String comment) {}
}
