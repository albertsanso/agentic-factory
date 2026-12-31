package dev.asf.changedelivery.core.application.checkdeployments;

import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Looks for deployments of releases in one repository that names its production environment. */
public class CheckDeploymentsCommand extends DomainCommand {

    private final String repository;

    public CheckDeploymentsCommand(String repository) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.repository = repository;
    }

    public String repository() {
        return repository;
    }
}
