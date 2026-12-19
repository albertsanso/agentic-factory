package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.WorkItemStatus;

/** Why an action of a person on a work item was not carried out. */
public sealed interface WorkItemRejection {

    record NotFound() implements WorkItemRejection {}

    record NotAllowed(WorkItemStatus status) implements WorkItemRejection {}
}
