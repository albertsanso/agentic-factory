package dev.asf.projectworkflow.core.domain.model;

import dev.asf.platform.kernel.WorkflowRef;
import java.time.Instant;

/**
 * What only a version from the portal has. Its definition is stored like that of a file. The {@code retired} fields are
 * null while projects can choose it.
 */
public record WorkflowPublication(
        WorkflowRef ref,
        WorkflowRef base,
        String title,
        String use,
        String publishedBy,
        Instant publishedAt,
        String reason,
        WorkflowDifference difference,
        String retiredBy,
        Instant retiredAt,
        String retireReason) {

    public boolean retired() {
        return retiredBy != null;
    }
}
