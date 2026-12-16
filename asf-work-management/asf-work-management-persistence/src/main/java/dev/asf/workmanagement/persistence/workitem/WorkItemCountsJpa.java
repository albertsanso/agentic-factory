package dev.asf.workmanagement.persistence.workitem;

import dev.asf.workmanagement.core.domain.model.WorkItemStatus;
import dev.asf.workmanagement.core.domain.port.WorkItemCounts;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.stereotype.Repository;

@Repository
public class WorkItemCountsJpa implements WorkItemCounts {

    private final WorkItemRepositoryHelper workItems;

    WorkItemCountsJpa(WorkItemRepositoryHelper workItems) {
        this.workItems = workItems;
    }

    @Override
    public Map<WorkItemStatus, Long> byStatus() {
        var counts = new EnumMap<WorkItemStatus, Long>(WorkItemStatus.class);
        workItems.countByStatus().forEach(row -> counts.put(row.status(), row.count()));
        return counts;
    }
}
