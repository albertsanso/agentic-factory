package dev.asf.operations.core.domain.event;

import dev.asf.operations.core.domain.model.DeploymentCheck;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

public class DeploymentRegressedEvent extends DomainEvent {

    private final transient DeploymentCheck check;

    public DeploymentRegressedEvent(DeploymentCheck check) {
        super(ZonedDateTime.now(), check.id().toString());
        this.check = check;
    }

    public DeploymentCheck check() {
        return check;
    }
}
