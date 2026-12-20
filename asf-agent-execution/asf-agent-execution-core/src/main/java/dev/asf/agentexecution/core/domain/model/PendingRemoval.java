package dev.asf.agentexecution.core.domain.model;

import dev.asf.platform.kernel.RunId;

/** A sandbox that no claim needs any more and that is not known to be removed. */
public record PendingRemoval(RunId runId, int attempt) {}
