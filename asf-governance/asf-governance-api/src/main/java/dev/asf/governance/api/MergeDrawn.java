package dev.asf.governance.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;

/** A merge without a person was recorded, and {@code drawn} for review or not. */
public record MergeDrawn(WorkItemId workItemId, boolean drawn) implements DomainEvent {}
