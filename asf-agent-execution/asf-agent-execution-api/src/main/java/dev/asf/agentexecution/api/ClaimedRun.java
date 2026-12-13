package dev.asf.agentexecution.api;

import dev.asf.platform.kernel.RunId;
import java.time.Duration;
import java.util.List;

/**
 * {@code attempt} identifies the claim: results from an earlier, expired claim are ignored. The worker
 * must renew the claim within {@code lease}, or another worker may take the run. {@code previous} holds
 * what the earlier stages of the same work item produced, oldest first. {@code token} lets the tool gateway
 * act for this claim, and stops working when the claim ends.
 */
public record ClaimedRun(
        RunId runId, int attempt, String token, AgentTask task, List<StageOutput> previous, Duration lease) {}
