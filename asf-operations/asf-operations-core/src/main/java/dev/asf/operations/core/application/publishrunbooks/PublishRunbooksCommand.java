package dev.asf.operations.core.application.publishrunbooks;

import dev.asf.operations.core.domain.model.Runbook;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** The runbooks of the files, at the start of the process. */
public class PublishRunbooksCommand extends DomainCommand {

    private final List<Runbook> runbooks;

    public PublishRunbooksCommand(List<Runbook> runbooks) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.runbooks = List.copyOf(runbooks);
    }

    public List<Runbook> runbooks() {
        return runbooks;
    }
}
