package dev.asf.orchestrator.dbos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.platform.kernel.WorkflowRef;
import dev.asf.workmanagement.api.WorkItemStatus;
import dev.asf.workmanagement.api.WorkItemView;
import dev.dbos.transact.json.DBOSJavaSerializer;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** DBOS reads the results of steps that an earlier release stored. */
class StoredWorkItemViewTest {

    @Test
    void aViewStoredWithoutTheIssueCanBeRead() {
        var view = new WorkItemView(
                new WorkItemId(new UUID(0, 1)), "demo", "default", "Do it", WorkItemStatus.RECEIVED, null, null,
                List.of(), 0, new WorkflowRef("simple", "2.0.0"), "ann", false, false, null);
        var serializer = DBOSJavaSerializer.INSTANCE;
        var stored = serializer.serialize(view);
        var earlier = stored.replaceAll(",\"(issue|question)\":null", "");

        var read = (WorkItemView) serializer.deserialize(earlier);

        assertEquals(view, read);
        assertNull(read.issue());
        assertNull(read.question());
    }
}
