package dev.asf.changedelivery.core.domain.event;

import dev.asf.changedelivery.core.domain.model.Deployment;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.List;
import org.albertsanso.commons.event.DomainEvent;

public class ReleaseDeployedEvent extends DomainEvent {

    private final transient Deployment deployment;
    private final String version;
    private final List<WorkItemId> workItems;

    public ReleaseDeployedEvent(Deployment deployment, String version, List<WorkItemId> workItems) {
        super(ZonedDateTime.now(), deployment.project() + "/" + deployment.number());
        this.deployment = deployment;
        this.version = version;
        this.workItems = List.copyOf(workItems);
    }

    public Deployment deployment() {
        return deployment;
    }

    public String version() {
        return version;
    }

    public List<WorkItemId> workItems() {
        return workItems;
    }
}
