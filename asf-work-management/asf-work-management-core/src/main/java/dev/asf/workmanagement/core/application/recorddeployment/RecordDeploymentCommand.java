package dev.asf.workmanagement.core.application.recorddeployment;

import dev.asf.platform.kernel.WorkItemId;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** These work items are in production, with the release {@code version} or, if that is null, without one. */
public class RecordDeploymentCommand extends DomainCommand {

    private final List<WorkItemId> workItems;
    private final String version;
    private final Instant deployedAt;

    public RecordDeploymentCommand(List<WorkItemId> workItems, String version, Instant deployedAt) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.workItems = List.copyOf(workItems);
        this.version = version;
        this.deployedAt = deployedAt;
    }

    public List<WorkItemId> workItems() {
        return workItems;
    }

    public String version() {
        return version;
    }

    public Instant deployedAt() {
        return deployedAt;
    }
}
