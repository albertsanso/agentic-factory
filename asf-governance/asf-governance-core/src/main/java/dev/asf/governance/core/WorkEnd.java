package dev.asf.governance.core;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;

/** That a work item ended; {@code done} is false if it was cancelled. */
public record WorkEnd(WorkItemId workItemId, Instant at, boolean done) {}
