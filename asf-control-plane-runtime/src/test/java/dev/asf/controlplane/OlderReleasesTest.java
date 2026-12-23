package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.agentexecution.api.FailureCause;
import dev.asf.agentexecution.api.RunResult;
import dev.asf.governance.api.GateDecided;
import dev.asf.platform.kernel.RunId;
import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.api.WorkItemCancelled;
import java.time.Instant;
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
    void aFailureWithoutACauseIsThatOfTheFactory() {
        assertThat(json.readValue("{\"reason\":\"It broke\"}", RunResult.Failed.class))
                .isEqualTo(new RunResult.Failed("It broke", FailureCause.FACTORY));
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
