package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.PlannedTask;
import dev.asf.workmanagement.core.domain.model.TaskProgress;

/** One task of a plan and where it stands, as a query answers it. */
public record TaskDetails(PlannedTask task, TaskProgress progress) {}
