package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.model.StageReport;
import dev.asf.platform.kernel.RunId;
import java.time.Duration;
import java.util.List;

/**
 * The run that a worker got, with the only copy of its token. {@code previous} holds what the earlier stages
 * of the same work item produced, oldest first.
 */
public record RunClaim(
        RunId runId, int attempt, String token, RunTask task, List<StageReport> previous, Duration lease) {}
