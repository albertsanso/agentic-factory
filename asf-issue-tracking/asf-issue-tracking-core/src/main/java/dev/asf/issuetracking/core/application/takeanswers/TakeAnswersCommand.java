package dev.asf.issuetracking.core.application.takeanswers;

import dev.asf.issuetracking.core.domain.model.TrackedRepository;
import java.time.ZonedDateTime;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Takes the comments that answer open questions of a repository. */
public class TakeAnswersCommand extends DomainCommand {

    private final TrackedRepository repository;

    public TakeAnswersCommand(TrackedRepository repository) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.repository = repository;
    }

    public TrackedRepository repository() {
        return repository;
    }
}
