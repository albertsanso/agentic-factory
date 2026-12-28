package dev.asf.preview.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;

/** A preview shows a version: its application is ready. {@code version} names the change or the commit. */
public record PreviewVersionShown(WorkItemId workItemId, int generation, String version) implements DomainEvent {}
