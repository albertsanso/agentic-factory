package dev.asf.governance.core.application.findrecordedrisks;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a {@code Map} from {@code WorkItemId} to the latest {@code RiskAssessment}. */
public class FindRecordedRisksQuery extends DomainQuery {

    private final Set<WorkItemId> workItemIds;

    public FindRecordedRisksQuery(Collection<WorkItemId> workItemIds) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemIds = Set.copyOf(workItemIds);
    }

    public Set<WorkItemId> workItemIds() {
        return workItemIds;
    }
}
