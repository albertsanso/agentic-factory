package dev.asf.preview.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;

/** A preview ended, because it was stopped, failed or was no longer needed. {@code stoppedBy} is the person who stopped it, or null. */
public record PreviewEnded(WorkItemId workItemId, String reason, String stoppedBy) implements DomainEvent {}
