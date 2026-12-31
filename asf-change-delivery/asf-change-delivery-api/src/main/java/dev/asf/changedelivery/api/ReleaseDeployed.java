package dev.asf.changedelivery.api;

import dev.asf.platform.kernel.DomainEvent;
import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.util.List;

/** One repository of a release is in production for the first time, with these work items. */
public record ReleaseDeployed(
        String project, int number, String version, String repository, String environment, Instant deployedAt,
        List<WorkItemId> workItems)
        implements DomainEvent {

    public ReleaseDeployed {
        workItems = List.copyOf(workItems);
    }
}
