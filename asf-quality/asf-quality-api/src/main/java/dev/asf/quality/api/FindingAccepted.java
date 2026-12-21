package dev.asf.quality.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;

/** A person accepted a finding of a work item as a false positive. */
public record FindingAccepted(WorkItemId workItemId, String fingerprint, String actor) implements DomainEvent {}
