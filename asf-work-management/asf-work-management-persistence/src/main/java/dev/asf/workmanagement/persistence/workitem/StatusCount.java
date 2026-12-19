package dev.asf.workmanagement.persistence.workitem;

import dev.asf.workmanagement.core.domain.model.WorkItemStatus;

record StatusCount(WorkItemStatus status, long count) {}
