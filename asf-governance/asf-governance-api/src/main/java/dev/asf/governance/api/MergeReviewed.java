package dev.asf.governance.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;

/** {@code actor} reviewed a change that was merged without a person. The description of a defect is not in it. */
public record MergeReviewed(WorkItemId workItemId, boolean defect, String actor) implements DomainEvent {}
