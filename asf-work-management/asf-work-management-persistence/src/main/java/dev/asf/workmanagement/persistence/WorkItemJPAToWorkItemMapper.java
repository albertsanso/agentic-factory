package dev.asf.workmanagement.persistence;

import dev.asf.platform.kernel.WorkItemId;
import dev.asf.workmanagement.core.model.WorkItem;
import java.util.function.Function;
import org.springframework.stereotype.Component;

@Component
class WorkItemJPAToWorkItemMapper implements Function<WorkItemJPA, WorkItem> {

    @Override
    public WorkItem apply(WorkItemJPA jpa) {
        return jpa == null
                ? null
                : WorkItem.createExisting(
                        new WorkItemId(jpa.id),
                        jpa.intentId,
                        jpa.repository,
                        jpa.description,
                        jpa.status,
                        jpa.stage,
                        jpa.blockedReason);
    }
}
