package dev.asf.workmanagement.core;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;

/**
 * A place in the list of work items: right after the one that arrived at {@code receivedAt} and has the ID
 * {@code id}. New work does not move it, as a number would.
 */
public record PageStart(Instant receivedAt, WorkItemId id) {}
