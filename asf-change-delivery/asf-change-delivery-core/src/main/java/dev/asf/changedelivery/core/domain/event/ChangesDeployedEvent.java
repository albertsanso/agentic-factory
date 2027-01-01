package dev.asf.changedelivery.core.domain.event;

import dev.asf.changedelivery.core.domain.model.Deployment;
import dev.asf.platform.kernel.WorkItemId;
import java.time.ZonedDateTime;
import java.util.List;
import org.albertsanso.commons.event.DomainEvent;

public class ChangesDeployedEvent extends DomainEvent {

    private final transient Deployment deployment;
    private final List<WorkItemId> workItems;

    public ChangesDeployedEvent(Deployment deployment, List<WorkItemId> workItems) {
        super(ZonedDateTime.now(), deployment.id().toString());
        this.deployment = deployment;
        this.workItems = List.copyOf(workItems);
    }

    public Deployment deployment() {
        return deployment;
    }

    public List<WorkItemId> workItems() {
        return workItems;
    }
}
