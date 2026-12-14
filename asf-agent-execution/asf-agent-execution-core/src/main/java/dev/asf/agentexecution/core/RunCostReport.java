package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.Cost;
import dev.asf.platform.kernel.WorkItemId;

/** The cost of a run over all its attempts, and that of all runs of its work item. */
public record RunCostReport(WorkItemId workItemId, Cost run, Cost workItem) {}
