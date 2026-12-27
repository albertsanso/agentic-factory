package dev.asf.preview.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;

/** A person started a preview of a work item. */
public record PreviewStarted(WorkItemId workItemId, String startedBy) implements DomainEvent {}
