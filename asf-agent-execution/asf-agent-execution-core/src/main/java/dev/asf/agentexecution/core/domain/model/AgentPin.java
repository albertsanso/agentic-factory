package dev.asf.agentexecution.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;

/** The version of a role that a work item uses, from its first run of that role on. */
public record AgentPin(WorkItemId workItemId, String role, AgentVersionNumber version) {}
