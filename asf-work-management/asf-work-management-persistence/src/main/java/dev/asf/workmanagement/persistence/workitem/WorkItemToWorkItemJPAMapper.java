package dev.asf.workmanagement.persistence.workitem;

import dev.asf.workmanagement.core.domain.model.WorkItem;
import java.util.function.Function;
import org.springframework.stereotype.Component;

@Component
class WorkItemToWorkItemJPAMapper implements Function<WorkItem, WorkItemJPA> {

    @Override
    public WorkItemJPA apply(WorkItem workItem) {
        if (workItem == null) {
            return null;
        }
        var jpa = new WorkItemJPA();
        jpa.id = workItem.id().value();
        jpa.intentId = workItem.intentId();
        jpa.repository = workItem.repository();
        jpa.description = workItem.description();
        jpa.status = workItem.status();
        jpa.stage = workItem.stage();
        jpa.blockedReason = workItem.blockedReason();
        return jpa;
    }
}
