package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;

/** The work items whose changes a deployment to production brought there, since the deployment before it. */
public record ChangesDeployed(String repository, Instant deployedAt, List<WorkItemId> workItems)
        implements DomainEvent {

    public ChangesDeployed {
        workItems = List.copyOf(workItems);
    }
}
