package dev.asf.operations.core.domain.event;

import dev.asf.operations.core.domain.model.Runbook;
import java.time.ZonedDateTime;
import org.albertsanso.commons.event.DomainEvent;

public class RunbookApprovedEvent extends DomainEvent {

    private final transient Runbook runbook;

    public RunbookApprovedEvent(Runbook runbook) {
        super(ZonedDateTime.now(), runbook.name() + "@" + runbook.version());
        this.runbook = runbook;
    }

    public Runbook runbook() {
        return runbook;
    }
}
