package dev.asf.governance.core.application.findtiers;

import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import org.albertsanso.commons.query.DomainQuery;

/** Answers with a {@code Map} from {@code WorkItemId} to {@code RiskTier}, without those that were not assessed. */
public class FindTiersQuery extends DomainQuery {

    private final Set<WorkItemId> workItemIds;

    public FindTiersQuery(Collection<WorkItemId> workItemIds) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItemIds = Set.copyOf(workItemIds);
    }

    public Set<WorkItemId> workItemIds() {
        return workItemIds;
    }
}
