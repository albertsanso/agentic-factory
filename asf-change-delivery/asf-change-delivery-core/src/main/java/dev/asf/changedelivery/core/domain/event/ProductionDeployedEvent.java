package dev.asf.changedelivery.core.domain.event;

import dev.asf.changedelivery.core.domain.model.Deployment;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

public class ProductionDeployedEvent extends DomainEvent {

    private final transient Deployment deployment;

    public ProductionDeployedEvent(Deployment deployment) {
        super(ZonedDateTime.now(), deployment.id().toString());
        this.deployment = deployment;
    }

    public Deployment deployment() {
        return deployment;
    }
}
