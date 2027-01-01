package dev.asf.changedelivery.core.application.readdeployedwork;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Works out what a deployment to production brought there. */
public class ReadDeployedWorkCommand extends DomainCommand {

    private final UUID deploymentId;

    public ReadDeployedWorkCommand(UUID deploymentId) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.deploymentId = deploymentId;
    }

    public UUID deploymentId() {
        return deploymentId;
    }
}
