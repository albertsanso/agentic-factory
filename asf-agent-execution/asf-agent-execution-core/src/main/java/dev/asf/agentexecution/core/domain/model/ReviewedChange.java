package dev.asf.agentexecution.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;

/**
 * A change that the factory merged and a person reviewed. {@code role} and {@code version} are those that answer for
 * it: of the stage to which defects return.
 */
public record ReviewedChange(
        WorkItemId workItemId, String role, AgentVersionNumber version, boolean defect, Instant reviewedAt) {}
