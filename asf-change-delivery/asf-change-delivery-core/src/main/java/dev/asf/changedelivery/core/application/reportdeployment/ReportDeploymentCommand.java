package dev.asf.changedelivery.core.application.reportdeployment;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** A person or a pipeline says that a release was deployed. */
public class ReportDeploymentCommand extends DomainCommand {

    private final String project;
    private final int number;
    private final String repository;
    private final String environment;
    private final Instant deployedAt;
    private final String url;
    private final String person;

    public ReportDeploymentCommand(
            String project, int number, String repository, String environment, Instant deployedAt, String url,
            String person) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.project = project;
        this.number = number;
        this.repository = repository;
        this.environment = environment;
        this.deployedAt = deployedAt;
        this.url = url;
        this.person = person;
    }

    public String project() {
        return project;
    }

    public int number() {
        return number;
    }

    public String repository() {
        return repository;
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
