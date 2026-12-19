package dev.asf.controlplane;

import static org.assertj.core.api.Assertions.assertThat;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.execution.api.ChangeSet;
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
 * What older releases send and record, read by this one, and the other way round. Processes from before rework rounds
 * know no {@code threeWay}. With the strictest settings of Jackson, which refuse a missing primitive.
 */
class OlderReleasesTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void changesOfAnOlderExecutionAreNoThreeWayMerge() {
        var changes = json.readValue("{\"baseCommit\":\"abc\",\"patch\":\"diff\"}", ChangeSet.class);

        assertThat(changes).isEqualTo(new ChangeSet("abc", "diff", false));
    }

    @Test
    void aStartingPointOfAnOlderControlPlaneIsNoThreeWayMerge() {
        var change = json.readValue("{\"baseCommit\":\"abc\",\"patch\":\"diff\"}", CodeChange.class);

        assertThat(change).isEqualTo(new CodeChange("abc", "diff", false));
    }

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
