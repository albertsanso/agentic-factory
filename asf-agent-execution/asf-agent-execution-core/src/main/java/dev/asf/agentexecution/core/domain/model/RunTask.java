package dev.asf.agentexecution.core.domain.model;

import dev.asf.platform.kernel.WorkItemId;

/** What an agent must do: one stage of a work item. */
public record RunTask(WorkItemId workItemId, String stage, String agentRole, String repository, String instructions) {}
