package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** The IDs of the work of a label of an issue follow from the label, so that seeing it again finds the same work. */
public final class IssueWorkIds {

    private IssueWorkIds() {}

    public static WorkItemId workItem(String label) {
        return new WorkItemId(idOf("issue-work-item:", label));
    }

    public static UUID intent(String label) {
        return idOf("issue-intent:", label);
    }

    private static UUID idOf(String kind, String label) {
        return UUID.nameUUIDFromBytes((kind + label).getBytes(StandardCharsets.UTF_8));
    }
}
