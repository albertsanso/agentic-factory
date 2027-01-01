package dev.asf.issuetracking.core.application.lookatissues;

import dev.asf.issuetracking.core.domain.model.TrackedRepository;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Takes up new labels of a repository and starts the work that waits, as far as there is room. */
public class LookAtIssuesCommand extends DomainCommand {

    private final TrackedRepository repository;

    public LookAtIssuesCommand(TrackedRepository repository) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.repository = repository;
    }

    public TrackedRepository repository() {
        return repository;
    }
}
