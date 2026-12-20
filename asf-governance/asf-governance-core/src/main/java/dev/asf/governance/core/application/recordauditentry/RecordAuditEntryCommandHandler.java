package dev.asf.governance.core.application.recordauditentry;

import dev.asf.governance.core.domain.model.AuditEntry;
import dev.asf.governance.core.domain.port.AuditEntryRepository;
import org.albertsanso.commons.command.DomainCommandHandler;
import org.albertsanso.commons.command.DomainCommandResponse;

public class RecordAuditEntryCommandHandler extends DomainCommandHandler<RecordAuditEntryCommand> {

    private final AuditEntryRepository journal;

    public RecordAuditEntryCommandHandler(AuditEntryRepository journal) {
        this.journal = journal;
    }

    @Override
    public DomainCommandResponse handle(RecordAuditEntryCommand command) {
        var entry = AuditEntry.record(
                command.eventId(),
                command.recordedAt(),
                command.type(),
                command.workItemId(),
                command.runId(),
                command.actor(),
                command.actorSource(),
                command.detail());
        return DomainCommandResponse.successResponse(journal.append(entry));
    }
}
