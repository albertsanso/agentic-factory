package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.WorkItemId;

public record AgentTask(WorkItemId workItemId, String stage, String agentRole, String repository, String instructions) {}
