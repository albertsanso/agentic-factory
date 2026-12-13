package dev.asf.workmanagement.core;

import dev.asf.workmanagement.core.domain.model.WorkItemStatus;

/**
 * A person asked for something that the state of the work item does not allow. It is not an
 * {@code IllegalStateException}: Spring would translate that one on its way out of the repository.
 */
public class ActionNotAllowedException extends RuntimeException {

    private final WorkItemStatus status;

    public ActionNotAllowedException(WorkItemStatus status) {
        super("Not allowed while the work item is " + status);
        this.status = status;
    }

    public WorkItemStatus status() {
        return status;
    }
}
