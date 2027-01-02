package dev.asf.operations.core.application.publishrunbooks;

import dev.asf.operations.core.domain.port.RunbookRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

/** A published version never changes: a file that says something else stops the start. */
public class PublishRunbooksCommandHandler extends DomainCommandHandler<PublishRunbooksCommand> {

    private final RunbookRepository runbooks;

    public PublishRunbooksCommandHandler(RunbookRepository runbooks) {
        this.runbooks = runbooks;
    }

    @Override
    public DomainCommandResponse handle(PublishRunbooksCommand command) {
        for (var declared : command.runbooks()) {
            var published = runbooks.find(declared.name(), declared.version());
            if (published.isEmpty()) {
                runbooks.add(declared);
            } else if (!published.get().digest().equals(declared.digest())) {
                return DomainCommandResponse.failResponse(("The runbook %s@%s is published with other content. A "
                                + "published version never changes: add a higher version.")
                        .formatted(declared.name(), declared.version()));
            }
        }
        return DomainCommandResponse.successResponse(null);
    }
}
