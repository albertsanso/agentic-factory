package dev.asf.quality.core.domain.model;

import dev.asf.agentexecution.api.CodeChange;
import dev.asf.platform.kernel.WorkItemId;
import java.util.Optional;

/**
 * What a check looks at. {@code change} is what the run of the stage left, or empty if it changed nothing.
 */
public record CheckContext(
        Verification verification, WorkItemId workItemId, String repository, Optional<CodeChange> change) {

    public Criteria criteria() {
        return verification.criteria();
    }
}
