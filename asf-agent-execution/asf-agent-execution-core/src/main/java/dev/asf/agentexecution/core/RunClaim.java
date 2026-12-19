package dev.asf.agentexecution.core;

import dev.asf.agentexecution.core.domain.model.RunTask;
import dev.asf.agentexecution.core.domain.model.StageReport;
import dev.asf.platform.kernel.RunId;
import java.time.Duration;
import java.util.List;

/**
 * The run that a worker got, with the only copy of its token. {@code previous} holds what the earlier stages
 * of the same work item produced, oldest first, {@code prompt} is that of the agent version of the run, and {@code report} the type
 * of the report that it must produce.
 */
public record RunClaim(
        RunId runId,
        int attempt,
        String token,
        RunTask task,
        String prompt,
        List<StageReport> previous,
        Duration lease,
        ReportShape report) {}
