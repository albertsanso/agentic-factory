package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.time.Duration;
import java.util.List;

/**
 * {@code attempt} identifies the claim: results from an earlier, expired claim are ignored. The worker
 * must renew the claim within {@code lease}, or another worker may take the run. {@code previous} holds
 * what the earlier stages of the same work item produced, oldest first. {@code token} lets the tool gateway
 * act for this claim, and stops working when the claim ends. {@code report} is the type of the report the run
 * must produce, or null from an older release.
 */
public record ClaimedRun(
        RunId runId,
        int attempt,
        String token,
        AgentTask task,
        List<StageOutput> previous,
        Duration lease,
        ReportType report) {

    /** A claim as an older release of the control plane makes it, without the type of the report. */
    public ClaimedRun(
            RunId runId, int attempt, String token, AgentTask task, List<StageOutput> previous, Duration lease) {
        this(runId, attempt, token, task, previous, lease, null);
    }
}
