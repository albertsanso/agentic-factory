package dev.asf.agentexecution.core.application.recordegress;

import dev.asf.agentexecution.core.domain.model.EgressRequest;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.albertsanso.commons.command.DomainCommand;

/** Stores requests that left a sandbox, with or without the tool call that caused them. Repeating it changes nothing. */
public class RecordEgressCommand extends DomainCommand {

    private final List<EgressRequest> requests;

    public RecordEgressCommand(List<EgressRequest> requests) {
        super(ZonedDateTime.now(), UUID.randomUUID().toString());
        this.requests = List.copyOf(requests);
    }

    public List<EgressRequest> requests() {
        return requests;
    }
}
