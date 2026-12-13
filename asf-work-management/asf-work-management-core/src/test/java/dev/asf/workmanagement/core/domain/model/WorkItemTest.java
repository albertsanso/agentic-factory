package dev.asf.workmanagement.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.domain.event.IntentReceivedEvent;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WorkItemTest {

    private final Intent intent = Intent.createNew("api", "requester", "demo", "Add an endpoint", Instant.EPOCH);

    @Test
    void aNewWorkItemTakesTheIntentAndAnnouncesItself() {
        var workItem = WorkItem.createNew(intent);

        assertEquals(WorkItemStatus.RECEIVED, workItem.status());
        assertEquals(intent.id(), workItem.intentId());
        assertEquals("demo", workItem.repository());
        assertEquals("Add an endpoint", workItem.description());
        assertEquals(1, workItem.getEvents().size());
        var event = assertInstanceOf(IntentReceivedEvent.class, workItem.getEvents().getFirst());
        assertEquals(workItem.id(), event.workItemId());
    }

    @Test
    void aLoadedWorkItemRecordsNoEvents() {
        assertFalse(existing(WorkItemStatus.RECEIVED, null, null).hasEvents());
    }

    @Test
    void enteringAStageEndsABlock() {
        var workItem = existing(WorkItemStatus.BLOCKED, "implement", "Which service?");

        workItem.enterStage("implement");

        assertEquals(WorkItemStatus.IN_PROGRESS, workItem.status());
        assertEquals("implement", workItem.stage());
        assertNull(workItem.blockedReason());
    }

    @Test
    void blockingKeepsTheStage() {
        var workItem = existing(WorkItemStatus.IN_PROGRESS, "test", null);

        workItem.block("red build");

        assertEquals(WorkItemStatus.BLOCKED, workItem.status());
        assertEquals("test", workItem.stage());
        assertEquals("red build", workItem.blockedReason());
    }

    @Test
    void aDoneWorkItemCanOnlyBeCompletedAgain() {
        var workItem = existing(WorkItemStatus.IN_PROGRESS, "test", null);
        workItem.complete();

        workItem.complete();

        assertEquals(WorkItemStatus.DONE, workItem.status());
        assertEquals("test", workItem.stage());
        assertThrows(IllegalStateException.class, () -> workItem.enterStage("test"));
        assertThrows(IllegalStateException.class, () -> workItem.block("too late"));
    }

    @Test
    void anIntentNeedsEveryField() {
        assertThrows(
                IllegalArgumentException.class, () -> Intent.createNew("api", "requester", " ", "text", Instant.EPOCH));
        assertThrows(
                IllegalArgumentException.class, () -> Intent.createNew("api", "requester", "demo", null, Instant.EPOCH));
    }

    private static WorkItem existing(WorkItemStatus status, String stage, String blockedReason) {
        return WorkItem.createExisting(
                new WorkItemId(UUID.randomUUID()), UUID.randomUUID(), "demo", "text", status, stage, blockedReason);
    }
}
