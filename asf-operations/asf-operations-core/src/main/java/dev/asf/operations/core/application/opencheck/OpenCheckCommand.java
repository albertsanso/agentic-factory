package dev.asf.operations.core.application.opencheck;

import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** A commit reached the production environment of its repository. */
public class OpenCheckCommand extends DomainCommand {

    private final UUID deploymentId;
    private final String repository;
    private final String commit;
    private final Instant deployedAt;

    public OpenCheckCommand(UUID deploymentId, String repository, String commit, Instant deployedAt) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.deploymentId = deploymentId;
        this.repository = repository;
        this.commit = commit;
        this.deployedAt = deployedAt;
    }

    public UUID deploymentId() {
        return deploymentId;
    }

    public String repository() {
        return repository;
    }

    public String commit() {
        return commit;
    }

    public Instant deployedAt() {
        return deployedAt;
    }
}
