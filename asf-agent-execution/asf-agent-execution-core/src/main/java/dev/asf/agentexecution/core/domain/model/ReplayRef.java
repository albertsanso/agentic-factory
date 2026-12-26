package dev.asf.agentexecution.core.domain.model;

import dev.asf.platform.kernel.RunId;
import java.time.Instant;

/** One replay of a run, as the trace of that run names it. */
public record ReplayRef(RunId runId, RunStatus status, Instant requestedAt, String requestedBy) {}
