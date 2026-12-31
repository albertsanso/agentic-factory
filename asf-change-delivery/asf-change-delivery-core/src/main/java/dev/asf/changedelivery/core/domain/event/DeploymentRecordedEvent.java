package dev.asf.changedelivery.core.domain.event;

import dev.asf.changedelivery.core.domain.model.Deployment;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

public class DeploymentRecordedEvent extends DomainEvent {

    private final transient Deployment deployment;
    private final String version;
    private final String digest;

    public DeploymentRecordedEvent(Deployment deployment, String version, String digest) {
        super(ZonedDateTime.now(), deployment.project() + "/" + deployment.number());
        this.deployment = deployment;
        this.version = version;
        this.digest = digest;
    }

    public Deployment deployment() {
        return deployment;
    }

    public String version() {
        return version;
    }

    public String digest() {
        return digest;
    }
}
