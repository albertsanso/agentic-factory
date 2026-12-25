package dev.asf.agentexecution.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;
import java.util.UUID;

/**
 * The version of a role that a work item uses, from its first run of that role on. {@code canary} is the canary that
 * gave it the version, or null if it got the released one.
 */
public record AgentPin(WorkItemId workItemId, String role, AgentVersionNumber version, UUID canary) {

    /** With the released version. */
    public AgentPin(WorkItemId workItemId, String role, AgentVersionNumber version) {
        this(workItemId, role, version, null);
    }
}
