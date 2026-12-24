package dev.asf.workmanagement.core;

import static dev.asf.workmanagement.core.domain.model.WorkItemStatus.AWAITING_APPROVAL;
import static dev.asf.workmanagement.core.domain.model.WorkItemStatus.BLOCKED;
import static dev.asf.workmanagement.core.domain.model.WorkItemStatus.DELIVERING;
import static dev.asf.workmanagement.core.domain.model.WorkItemStatus.IN_PROGRESS;
import static dev.asf.workmanagement.core.domain.model.WorkItemStatus.IN_REVIEW;
import static dev.asf.workmanagement.core.domain.model.WorkItemStatus.PAUSED;
import static dev.asf.workmanagement.core.domain.model.WorkItemStatus.RECEIVED;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.core.StageCounts.Place;
import dev.asf.workmanagement.core.StageCounts.Row;
import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Each open work item in one place, in the order of the stages. */
class StageCountsTest {

    private static final WorkflowRef SIMPLE = new WorkflowRef("simple", "2.0.0");
    private static final WorkflowRef PLANNED = new WorkflowRef("planned", "1.0.0");
    private static final WorkflowRef REVIEW = new WorkflowRef("review", "1.0.0");
    private static final WorkflowRef GONE = new WorkflowRef("simple", "0.1.0");

    private static final Map<WorkflowRef, List<String>> STAGES = Map.of(
            SIMPLE, List.of("specify", "implement", "test", "review", "security"),
            PLANNED, List.of("specify", "plan", "implement", "test", "review", "security"),
            REVIEW, List.of("fetch", "review", "security", "post"));

    @Test
    void eachStatusHasItsPlace() {
        var counts = of(
                open(RECEIVED, null, SIMPLE, 1),
                open(BLOCKED, null, SIMPLE, 2),
                open(PAUSED, null, SIMPLE, 3),
                open(IN_PROGRESS, "implement", SIMPLE, 4),
                open(AWAITING_APPROVAL, "implement", SIMPLE, 5),
                open(BLOCKED, "implement", SIMPLE, 6),
                open(PAUSED, "implement", SIMPLE, 7),
                open(DELIVERING, "security", SIMPLE, 8),
                open(IN_REVIEW, "security", SIMPLE, 9));

        assertEquals(
                List.of(
                        new Row(Place.NOT_STARTED, null, 1, 0, 2, 3),
                        new Row(Place.STAGE, "implement", 4, 5, 6, 7),
                        new Row(Place.DELIVERY, null, 8, 0, 0, 0),
                        new Row(Place.REVIEW, null, 0, 9, 0, 0)),
                counts.rows());
        assertEquals(1 + 2 + 3 + 4 + 5 + 6 + 7 + 8 + 9, counts.open());
        // What waits on the platform of the repository is no decision that waits in the factory.
        assertEquals(5, counts.awaitingDecision());
    }

    @Test
    void workThatIsBlockedInDeliveryOrPausedInReviewIsCountedAtItsLastStage() {
        var counts = of(open(BLOCKED, "security", SIMPLE, 1), open(PAUSED, "security", SIMPLE, 1));

        assertEquals(List.of(new Row(Place.STAGE, "security", 0, 0, 1, 1)), counts.rows());
    }

    @Test
    void stagesWithOneNameAreOneRowInTheOrderOfTheVersionThatMostWorkFollows() {
        var counts = of(
                open(IN_PROGRESS, "implement", SIMPLE, 3),
                open(IN_PROGRESS, "security", SIMPLE, 3),
                open(IN_PROGRESS, "implement", PLANNED, 1),
                open(BLOCKED, "plan", PLANNED, 1),
                open(IN_PROGRESS, "specify", PLANNED, 1),
                open(IN_PROGRESS, "fetch", REVIEW, 1),
                open(IN_PROGRESS, "post", REVIEW, 1));

        assertEquals(
                List.of("fetch", "specify", "plan", "implement", "security", "post"),
                counts.rows().stream().map(Row::stage).toList());
        assertEquals(4, counts.rows().get(3).working());
        assertEquals(11, counts.open());
    }

    @Test
    void aVersionThatNobodyKnowsAnyMoreStillHasItsWorkCounted() {
        var counts = of(
                open(IN_PROGRESS, "deploy", GONE, 5),
                open(IN_PROGRESS, "test", GONE, 1),
                open(IN_PROGRESS, "implement", SIMPLE, 1));

        // Those that are known elsewhere take their place there.
        assertEquals(
                List.of("implement", "test", "deploy"),
                counts.rows().stream().map(Row::stage).toList());
        assertEquals(7, counts.open());
    }

    @Test
    void withoutOpenWorkThereIsNoRow() {
        assertEquals(List.of(), of().rows());
        assertEquals(0, of().open());
    }

    @Test
    void whatHasEndedIsNotOpen() {
        var ended = open(WorkItemStatus.DONE, "test", SIMPLE, 1);
        assertThrows(IllegalArgumentException.class, () -> of(ended));
    }

    private static OpenCount open(WorkItemStatus status, String stage, WorkflowRef workflow, int count) {
        return new OpenCount(status, stage, workflow, count);
    }

    private static StageCounts of(OpenCount... open) {
        return StageCounts.of(List.of(open), workflow -> STAGES.getOrDefault(workflow, List.of()));
    }
}
