package dev.asf.changedelivery.core.application.reportproductiondeployment;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/**
 * A person or pipeline says that a commit of a repository reached production. {@code environment} and {@code url} may
 * be null.
 */
public class ReportProductionDeploymentCommand extends DomainCommand {

    private final String repository;
    private final String commit;
    private final String environment;
    private final Instant deployedAt;
    private final String url;
    private final String person;

    public ReportProductionDeploymentCommand(
            String repository, String commit, String environment, Instant deployedAt, String url, String person) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.repository = repository;
        this.commit = commit;
        this.environment = environment;
        this.deployedAt = deployedAt;
        this.url = url;
        this.person = person;
    }

    public String repository() {
        return repository;
    }

    public String commit() {
        return commit;
    }

    public String environment() {
        return environment;
    }

    public Instant deployedAt() {
        return deployedAt;
    }

    public String url() {
        return url;
    }

    public String person() {
        return person;
    }
}
